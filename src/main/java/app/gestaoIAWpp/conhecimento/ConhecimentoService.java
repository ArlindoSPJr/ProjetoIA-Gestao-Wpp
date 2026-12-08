package app.gestaoIAWpp.conhecimento;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A base de conhecimento de uma loja: cadastra documentos (guardando o texto e os trechos com embedding), lista,
 * apaga e busca trechos (busca híbrida: candidatos vetoriais e lexicais fundidos por RRF e reranqueados, com corte pela
 * nota do reranker). Todo acesso é filtrado pela empresa (RN09 da spec do RAG; RN09 da spec da busca híbrida).
 */
@Service
public class ConhecimentoService {

    private static final int MAX_TITULO = 200;
    private static final int MAX_TEXTO = 20_000;
    private static final int MAX_ARQUIVO = 10 * 1024 * 1024;
    private static final int TENTATIVAS_ESTRUTURACAO = 2;
    private static final String AVISO_SEM_ESTRUTURA =
            "Não consegui organizar o texto em seções. Você pode adicionar títulos começando a linha com #.";

    private final DocumentoLojaRepository repository;
    private final VectorStore vectorStore;
    private final DivisorDeTrechos divisor;
    private final ConhecimentoProperties propriedades;
    private final ExtratorDeTexto extrator;
    private final VerificadorDeEstruturacao verificador;
    private final BuscaLexical buscaLexical;
    private final VoyageReranker reranker;

    ConhecimentoService(DocumentoLojaRepository repository, VectorStore vectorStore, DivisorDeTrechos divisor,
            ConhecimentoProperties propriedades, ExtratorDeTexto extrator, VerificadorDeEstruturacao verificador,
            BuscaLexical buscaLexical, VoyageReranker reranker) {
        this.repository = repository;
        this.vectorStore = vectorStore;
        this.divisor = divisor;
        this.propriedades = propriedades;
        this.extrator = extrator;
        this.verificador = verificador;
        this.buscaLexical = buscaLexical;
        this.reranker = reranker;
    }

    /**
     * Transcreve um PDF ou imagem para Markdown, sem gravar nada (RN01 a RN03). O tipo vem dos primeiros bytes do
     * arquivo.
     */
    public TextoPreparado prepararArquivo(ArquivoEnviado arquivo) {
        byte[] bytes = arquivo.conteudo();
        if (bytes.length == 0) {
            throw new DocumentoInvalidoException("O arquivo está vazio.");
        }
        if (bytes.length > MAX_ARQUIVO) {
            throw new ArquivoGrandeDemaisException();
        }
        TipoArquivo tipo = TipoArquivo.detectar(bytes).orElseThrow(TipoArquivoNaoSuportadoException::new);
        return new TextoPreparado(extrator.transcrever(bytes, tipo), null);
    }

    /**
     * Organiza em seções um texto sem títulos, sem gravar nada (RN04, RN05). Texto que já tem título volta como veio,
     * sem chamar o modelo. Senão o modelo tem até duas tentativas, e só uma saída que apenas insere títulos é aceita;
     * se as duas forem recusadas, volta o original com um aviso.
     */
    public TextoPreparado prepararTexto(String texto) {
        validarTexto(texto);
        if (texto.lines().anyMatch(linha -> DivisorDeTrechos.TITULO.matcher(linha).matches())) {
            return new TextoPreparado(texto, null);
        }
        for (int tentativa = 0; tentativa < TENTATIVAS_ESTRUTURACAO; tentativa++) {
            String estruturado = extrator.estruturar(texto);
            if (verificador.preservaOTexto(texto, estruturado)) {
                return new TextoPreparado(estruturado, null);
            }
        }
        return new TextoPreparado(texto, AVISO_SEM_ESTRUTURA);
    }

    @Transactional
    public DocumentoResumo cadastrar(UUID empresaId, NovoDocumento novo) {
        String titulo = validarTitulo(novo.titulo());
        if (novo.origem() == null) {
            throw new DocumentoInvalidoException("A origem é obrigatória.");
        }
        validarTexto(novo.texto());
        List<TrechoDividido> trechos = divisor.dividir(titulo, novo.texto(), propriedades.trecho().maxCaracteres());
        if (trechos.isEmpty()) {
            throw new DocumentoInvalidoException("O texto não tem conteúdo além dos títulos.");
        }
        DocumentoLoja documento = repository.save(new DocumentoLoja(empresaId, titulo, novo.origem(), novo.texto()));
        vectorStore.add(trechos.stream().map(trecho -> paraDocument(empresaId, documento, trecho)).toList());
        return resumo(documento);
    }

    @Transactional(readOnly = true)
    public List<DocumentoResumo> listar(UUID empresaId) {
        return repository.findByEmpresaIdOrderByCriadoEmDesc(empresaId).stream().map(ConhecimentoService::resumo).toList();
    }

    @Transactional
    public void apagar(UUID empresaId, UUID documentoId) {
        DocumentoLoja documento = repository.findByIdAndEmpresaId(documentoId, empresaId)
                .orElseThrow(DocumentoNaoEncontradoException::new);
        FilterExpressionBuilder filtro = new FilterExpressionBuilder();
        vectorStore.delete(filtro.and(
                filtro.eq("empresaId", empresaId.toString()),
                filtro.eq("documentoId", documentoId.toString())).build());
        repository.delete(documento);
    }

    /**
     * Os trechos que respondem à pergunta: os candidatos (vetoriais e lexicais, fundidos por RRF) são reordenados pelo
     * rerank, ficam os de nota maior ou igual ao corte de relevância, da maior nota para a menor, até o top K (RN05 a
     * RN09). Sem candidatos o rerank não é chamado. Falha do rerank propaga {@link FalhaRerankException}.
     */
    public List<TrechoEncontrado> buscar(UUID empresaId, String pergunta) {
        if (pergunta == null || pergunta.isBlank()) {
            throw new PerguntaInvalidaException();
        }
        List<Document> candidatos = candidatos(empresaId, pergunta);
        if (candidatos.isEmpty()) {
            return List.of();
        }
        List<NotaRelevancia> notas = reranker.reordenar(pergunta, candidatos.stream().map(Document::getText).toList());
        return notas.stream()
                .filter(nota -> nota.nota() >= propriedades.busca().corteRelevancia())
                .sorted(Comparator.comparingDouble(NotaRelevancia::nota).reversed())
                .limit(propriedades.busca().topK())
                .map(nota -> paraTrecho(candidatos.get(nota.indice())))
                .toList();
    }

    private static TrechoEncontrado paraTrecho(Document trecho) {
        return new TrechoEncontrado(
                (String) trecho.getMetadata().get("titulo"),
                (String) trecho.getMetadata().get("secao"),
                trecho.getText());
    }

    /**
     * Os trechos candidatos à resposta: os {@code candidatos} mais próximos por significado (sem corte de
     * similaridade) e os {@code candidatos} que casam por palavras, fundidos por RRF (RN02 a RN04).
     */
    List<Document> candidatos(UUID empresaId, String pergunta) {
        int limite = propriedades.busca().candidatos();
        SearchRequest pedido = SearchRequest.builder()
                .query(pergunta)
                .topK(limite)
                .similarityThreshold(SearchRequest.SIMILARITY_THRESHOLD_ACCEPT_ALL)
                .filterExpression(new FilterExpressionBuilder().eq("empresaId", empresaId.toString()).build())
                .build();
        return fundir(vectorStore.similaritySearch(pedido), buscaLexical.buscar(empresaId, pergunta, limite));
    }

    /**
     * Reciprocal Rank Fusion: cada trecho soma 1/(rrfK + posição) por lista em que aparece. Os trechos entram no mapa
     * na ordem vetorial e depois os só lexicais, e a ordenação é estável: no empate vence a melhor posição vetorial.
     */
    private List<Document> fundir(List<Document> vetoriais, List<Document> lexicais) {
        Map<String, Document> trechos = new LinkedHashMap<>();
        Map<String, Double> pontos = new HashMap<>();
        pontuar(vetoriais, trechos, pontos);
        pontuar(lexicais, trechos, pontos);
        return trechos.values().stream()
                .sorted(Comparator.comparing((Document trecho) -> pontos.get(trecho.getId())).reversed())
                .toList();
    }

    private void pontuar(List<Document> lista, Map<String, Document> trechos, Map<String, Double> pontos) {
        for (int i = 0; i < lista.size(); i++) {
            Document trecho = lista.get(i);
            trechos.putIfAbsent(trecho.getId(), trecho);
            pontos.merge(trecho.getId(), 1.0 / (propriedades.busca().rrfK() + i + 1), Double::sum);
        }
    }

    /** Valida o texto do documento: o cadastro (RN06) e a preparação de texto (RN04) usam esta mesma regra. */
    static void validarTexto(String texto) {
        if (texto == null || texto.isBlank()) {
            throw new DocumentoInvalidoException("O texto está vazio.");
        }
        if (texto.length() > MAX_TEXTO) {
            throw new DocumentoInvalidoException("O texto passa de 20.000 caracteres.");
        }
    }

    private static String validarTitulo(String titulo) {
        String aparado = titulo == null ? "" : titulo.strip();
        if (aparado.isEmpty()) {
            throw new DocumentoInvalidoException("O título é obrigatório.");
        }
        if (aparado.length() > MAX_TITULO) {
            throw new DocumentoInvalidoException("O título passa de 200 caracteres.");
        }
        return aparado;
    }

    private static Document paraDocument(UUID empresaId, DocumentoLoja documento, TrechoDividido trecho) {
        return Document.builder()
                .id(UUID.randomUUID().toString())
                .text(trecho.texto())
                .metadata(Map.of(
                        "empresaId", empresaId.toString(),
                        "documentoId", documento.getId().toString(),
                        "titulo", documento.getTitulo(),
                        "secao", trecho.secao(),
                        "ordem", trecho.ordem()))
                .build();
    }

    private static DocumentoResumo resumo(DocumentoLoja documento) {
        return new DocumentoResumo(documento.getId(), documento.getTitulo(), documento.getOrigem(), documento.getCriadoEm());
    }
}
