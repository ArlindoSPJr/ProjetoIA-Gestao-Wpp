package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ConhecimentoServiceTest {

	private static final UUID EMPRESA = UUID.randomUUID();
	private static final String TEXTO_COM_DUAS_SECOES = "# Frete\nEntregamos em 3 dias.\n# Troca\nTroca em até 7 dias.";

	@Mock
	private DocumentoLojaRepository repository;

	@Mock
	private VectorStore vectorStore;

	@Mock
	private ExtratorDeTexto extrator;

	@Mock
	private BuscaLexical buscaLexical;

	@Mock
	private VoyageReranker reranker;

	@Captor
	private ArgumentCaptor<List<Document>> documentosCaptor;

	private ConhecimentoService service;

	@BeforeEach
	void criarServico() {
		service = new ConhecimentoService(
				repository, vectorStore, new DivisorDeTrechos(), ConhecimentoTeste.propriedades(), extrator,
				new VerificadorDeEstruturacao(), buscaLexical, reranker);
	}

	private UUID idGeradoNoSave() {
		UUID id = UUID.randomUUID();
		when(repository.save(any(DocumentoLoja.class))).thenAnswer(invocacao -> {
			DocumentoLoja salvo = invocacao.getArgument(0);
			ReflectionTestUtils.setField(salvo, "id", id);
			return salvo;
		});
		return id;
	}

	private static DocumentoLoja documento(UUID id, String titulo, OrigemDocumento origem) {
		DocumentoLoja documento = new DocumentoLoja(EMPRESA, titulo, origem, "conteúdo");
		ReflectionTestUtils.setField(documento, "id", id);
		return documento;
	}

	private static Filter.Expression filtroEmpresa() {
		return new FilterExpressionBuilder().eq("empresaId", EMPRESA.toString()).build();
	}

	private List<Document> documentosAdicionados() {
		verify(vectorStore).add(documentosCaptor.capture());
		return documentosCaptor.getValue();
	}

	@Test
	@DisplayName("RN08 cadastra o documento e um trecho por seção, com os metadados do documento")
	void deveSalvarDocumentoEAdicionarTrechos_quandoDocumentoValido() {
		UUID id = idGeradoNoSave();

		DocumentoResumo resumo = service.cadastrar(EMPRESA,
				new NovoDocumento("Política da loja", TEXTO_COM_DUAS_SECOES, OrigemDocumento.TEXTO));

		assertThat(resumo.id()).isEqualTo(id);
		assertThat(resumo.titulo()).isEqualTo("Política da loja");
		assertThat(resumo.origem()).isEqualTo(OrigemDocumento.TEXTO);
		assertThat(resumo.criadoEm()).isNotNull();
		List<Document> trechos = documentosAdicionados();
		assertThat(trechos).hasSize(2);
		assertThat(trechos.get(0).getText()).isEqualTo("Política da loja > Frete\n\nEntregamos em 3 dias.");
		assertThat(trechos.get(0).getMetadata()).containsOnly(
				entry("empresaId", EMPRESA.toString()),
				entry("documentoId", id.toString()),
				entry("titulo", "Política da loja"),
				entry("secao", "Frete"),
				entry("ordem", 0));
		assertThat(trechos.get(1).getMetadata()).containsEntry("secao", "Troca").containsEntry("ordem", 1);
		assertThat(trechos).extracting(Document::getId).doesNotHaveDuplicates()
				.allSatisfy(trechoId -> assertThat(UUID.fromString(trechoId)).isNotNull());
	}

	@Test
	@DisplayName("T29 subdivide a seção com o limite de caracteres das propriedades")
	void deveSubdividirComOLimiteDasPropriedades_quandoSecaoPassaDoMaximoConfigurado() {
		ConhecimentoProperties padrao = ConhecimentoTeste.propriedades();
		ConhecimentoProperties propriedades = new ConhecimentoProperties(
				padrao.extracao(), new ConhecimentoProperties.Trecho(20), padrao.busca(), padrao.embedding(),
				padrao.rerank());
		service = new ConhecimentoService(
				repository, vectorStore, new DivisorDeTrechos(), propriedades, extrator, new VerificadorDeEstruturacao(),
				buscaLexical, reranker);
		idGeradoNoSave();
		String texto = "# A\n" + "a".repeat(9) + "\n\n" + "b".repeat(9) + "\n\n" + "c".repeat(9);

		service.cadastrar(EMPRESA, new NovoDocumento("Doc", texto, OrigemDocumento.TEXTO));

		List<Document> trechos = documentosAdicionados();
		assertThat(trechos).hasSize(2);
		assertThat(trechos).extracting(trecho -> trecho.getMetadata().get("ordem")).containsExactly(0, 1);
		assertThat(trechos).extracting(trecho -> trecho.getMetadata().get("secao")).containsExactly("A", "A");
	}

	@Test
	@DisplayName("T23 grava o título aparado e usa o aparado nos trechos")
	void deveGravarTituloAparado_quandoTituloTemEspacosNasBordas() {
		idGeradoNoSave();

		service.cadastrar(EMPRESA, new NovoDocumento("  Frete  ", "texto", OrigemDocumento.PDF));

		ArgumentCaptor<DocumentoLoja> salvo = ArgumentCaptor.forClass(DocumentoLoja.class);
		verify(repository).save(salvo.capture());
		assertThat(salvo.getValue().getTitulo()).isEqualTo("Frete");
		assertThat(salvo.getValue().getEmpresaId()).isEqualTo(EMPRESA);
		assertThat(salvo.getValue().getOrigem()).isEqualTo(OrigemDocumento.PDF);
		assertThat(salvo.getValue().getConteudo()).isEqualTo("texto");
		assertThat(documentosAdicionados().get(0).getMetadata()).containsEntry("titulo", "Frete");
	}

	@Test
	@DisplayName("T23 aceita título com exatamente 200 caracteres")
	void deveAceitar_quandoTituloTemExatamente200Caracteres() {
		idGeradoNoSave();

		assertThatCode(() -> service.cadastrar(EMPRESA,
				new NovoDocumento("t".repeat(200), "texto", OrigemDocumento.TEXTO))).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("T23 recusa título de 201 caracteres e não salva nada")
	void deveRecusar_quandoTituloTem201Caracteres() {
		assertThatThrownBy(() -> service.cadastrar(EMPRESA,
				new NovoDocumento("t".repeat(201), "texto", OrigemDocumento.TEXTO)))
				.isInstanceOf(DocumentoInvalidoException.class)
				.hasMessage("O título passa de 200 caracteres.");

		verifyNoInteractions(repository, vectorStore);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "   "})
	@DisplayName("T23 recusa título nulo, vazio ou só com espaços e não salva nada")
	void deveRecusar_quandoTituloEstaEmBranco(String titulo) {
		assertThatThrownBy(() -> service.cadastrar(EMPRESA, new NovoDocumento(titulo, "texto", OrigemDocumento.TEXTO)))
				.isInstanceOf(DocumentoInvalidoException.class)
				.hasMessage("O título é obrigatório.");

		verifyNoInteractions(repository, vectorStore);
	}

	@Test
	@DisplayName("T24 recusa origem nula sem chamar o repositório nem o VectorStore")
	void deveRecusar_quandoOrigemENula() {
		assertThatThrownBy(() -> service.cadastrar(EMPRESA, new NovoDocumento("Frete", "texto", null)))
				.isInstanceOf(DocumentoInvalidoException.class)
				.hasMessage("A origem é obrigatória.");

		verifyNoInteractions(repository, vectorStore);
	}

	@Test
	@DisplayName("T16 aceita texto com exatamente 20.000 caracteres")
	void deveAceitar_quandoTextoTemExatamente20000Caracteres() {
		idGeradoNoSave();

		service.cadastrar(EMPRESA, new NovoDocumento("Frete", "a".repeat(20_000), OrigemDocumento.TEXTO));

		assertThat(documentosAdicionados()).hasSize(10);
	}

	@Test
	@DisplayName("T16 recusa texto com 20.001 caracteres e não salva nada")
	void deveRecusar_quandoTextoTem20001Caracteres() {
		assertThatThrownBy(() -> service.cadastrar(EMPRESA,
				new NovoDocumento("Frete", "a".repeat(20_001), OrigemDocumento.TEXTO)))
				.isInstanceOf(DocumentoInvalidoException.class)
				.hasMessage("O texto passa de 20.000 caracteres.");

		verifyNoInteractions(repository, vectorStore);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", " \n\t "})
	@DisplayName("T16 recusa texto nulo, vazio ou em branco e não salva nada")
	void deveRecusar_quandoTextoEstaEmBranco(String texto) {
		assertThatThrownBy(() -> service.cadastrar(EMPRESA, new NovoDocumento("Frete", texto, OrigemDocumento.TEXTO)))
				.isInstanceOf(DocumentoInvalidoException.class)
				.hasMessage("O texto está vazio.");

		verifyNoInteractions(repository, vectorStore);
	}

	@Test
	@DisplayName("T16 validarTexto mede o comprimento bruto, sem aparar")
	void deveContarOComprimentoBruto_quandoValidaOTexto() {
		assertThatThrownBy(() -> ConhecimentoService.validarTexto(" " + "a".repeat(20_000)))
				.isInstanceOf(DocumentoInvalidoException.class)
				.hasMessage("O texto passa de 20.000 caracteres.");
	}

	@Test
	@DisplayName("T59 recusa texto só com títulos (RN06), que não gera trecho, sem gravar nada")
	void deveRecusar_quandoTextoSoTemTitulos() {
		assertThatThrownBy(() -> service.cadastrar(EMPRESA,
				new NovoDocumento("Frete", "# Política\n## Prazo", OrigemDocumento.TEXTO)))
				.isInstanceOf(DocumentoInvalidoException.class)
				.hasMessage("O texto não tem conteúdo além dos títulos.");

		verifyNoInteractions(repository, vectorStore);
	}

	@Test
	@DisplayName("RN10 lista os documentos da empresa na ordem do repositório")
	void deveListarResumosNaOrdemDoRepositorio_quandoHaDocumentos() {
		UUID primeiro = UUID.randomUUID();
		UUID segundo = UUID.randomUUID();
		when(repository.findByEmpresaIdOrderByCriadoEmDesc(EMPRESA)).thenReturn(List.of(
				documento(primeiro, "Frete", OrigemDocumento.PDF),
				documento(segundo, "Troca", OrigemDocumento.IMAGEM)));

		List<DocumentoResumo> resumos = service.listar(EMPRESA);

		assertThat(resumos).extracting(DocumentoResumo::id).containsExactly(primeiro, segundo);
		assertThat(resumos).extracting(DocumentoResumo::titulo).containsExactly("Frete", "Troca");
		assertThat(resumos).extracting(DocumentoResumo::origem)
				.containsExactly(OrigemDocumento.PDF, OrigemDocumento.IMAGEM);
		assertThat(resumos).extracting(DocumentoResumo::criadoEm).doesNotContainNull();
	}

	@Test
	@DisplayName("RN10 devolve lista vazia quando a empresa não tem documentos")
	void deveListarVazio_quandoNaoHaDocumentos() {
		when(repository.findByEmpresaIdOrderByCriadoEmDesc(EMPRESA)).thenReturn(List.of());

		assertThat(service.listar(EMPRESA)).isEmpty();
	}

	@Test
	@DisplayName("RN11 apaga os trechos da empresa e o documento")
	void deveApagarTrechosEDocumento_quandoDocumentoExiste() {
		UUID id = UUID.randomUUID();
		DocumentoLoja documento = documento(id, "Frete", OrigemDocumento.TEXTO);
		when(repository.findByIdAndEmpresaId(id, EMPRESA)).thenReturn(Optional.of(documento));

		service.apagar(EMPRESA, id);

		FilterExpressionBuilder filtro = new FilterExpressionBuilder();
		verify(vectorStore).delete(filtro.and(
				filtro.eq("empresaId", EMPRESA.toString()),
				filtro.eq("documentoId", id.toString())).build());
		verify(repository).delete(documento);
	}

	@Test
	@DisplayName("T35 não apaga nada quando o documento é de outra empresa")
	void deveLancarNaoEncontrado_quandoDocumentoNaoEDaEmpresa() {
		UUID id = UUID.randomUUID();
		when(repository.findByIdAndEmpresaId(id, EMPRESA)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.apagar(EMPRESA, id))
				.isInstanceOf(DocumentoNaoEncontradoException.class)
				.hasMessage("Documento não encontrado.");

		verify(vectorStore, never()).delete(any(Filter.Expression.class));
		verify(repository, never()).delete(any(DocumentoLoja.class));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "   "})
	@DisplayName("BH01 recusa pergunta nula ou em branco sem chamar nenhum serviço externo")
	void deveRecusar_quandoPerguntaEstaEmBranco(String pergunta) {
		assertThatThrownBy(() -> service.buscar(EMPRESA, pergunta))
				.isInstanceOf(PerguntaInvalidaException.class)
				.hasMessage("Informe a pergunta sobre a loja.");

		verifyNoInteractions(vectorStore, buscaLexical, reranker);
	}

	@Test
	@DisplayName("BH02 buscar consulta os dois índices com 20 candidatos, sem corte de similaridade e com o filtro da empresa")
	void deveConsultarOsDoisIndicesComOsParametrosDosCandidatos_quandoBuscar() {
		listas(List.of(), List.of());

		service.buscar(EMPRESA, "Qual o prazo de entrega?");

		ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
		verify(vectorStore).similaritySearch(captor.capture());
		SearchRequest pedido = captor.getValue();
		assertThat(pedido.getQuery()).isEqualTo("Qual o prazo de entrega?");
		assertThat(pedido.getTopK()).isEqualTo(20);
		assertThat(pedido.getSimilarityThreshold()).isEqualTo(SearchRequest.SIMILARITY_THRESHOLD_ACCEPT_ALL);
		assertThat(pedido.getFilterExpression()).isEqualTo(filtroEmpresa());
		verify(buscaLexical).buscar(EMPRESA, "Qual o prazo de entrega?", 20);
	}

	@Test
	@DisplayName("BH06 sem candidatos devolve lista vazia sem chamar o rerank")
	void deveDevolverVazioSemChamarORerank_quandoNaoHaCandidatos() {
		listas(List.of(), List.of());

		assertThat(service.buscar(EMPRESA, "pergunta")).isEmpty();

		verifyNoInteractions(reranker);
	}

	@Test
	@DisplayName("BH07 o corte de relevância é inclusivo: a nota 0,5 fica e a 0,49 sai")
	void deveManterONotaIgualAoCorte_quandoOutraFicaAbaixo() {
		listas(List.of(trecho("A"), trecho("B")), List.of());
		when(reranker.reordenar(any(String.class), anyList()))
				.thenReturn(List.of(new NotaRelevancia(0, 0.49), new NotaRelevancia(1, 0.5)));

		List<TrechoEncontrado> trechos = service.buscar(EMPRESA, "pergunta");

		assertThat(trechos).containsExactly(new TrechoEncontrado("Título B", "Seção B", "texto B"));
	}

	@Test
	@DisplayName("BH08 com mais trechos acima do corte que o top K, devolve 4 da maior nota para a menor")
	void deveDevolverOsQuatroDeMaiorNota_quandoSeisPassamDoCorte() {
		listas(List.of(trecho("A"), trecho("B"), trecho("C"), trecho("D"), trecho("E"), trecho("F")), List.of());
		when(reranker.reordenar(any(String.class), anyList())).thenReturn(List.of(
				new NotaRelevancia(0, 0.6), new NotaRelevancia(1, 0.9), new NotaRelevancia(2, 0.7),
				new NotaRelevancia(3, 0.95), new NotaRelevancia(4, 0.55), new NotaRelevancia(5, 0.8)));

		List<TrechoEncontrado> trechos = service.buscar(EMPRESA, "pergunta");

		assertThat(trechos).extracting(TrechoEncontrado::texto)
				.containsExactly("texto D", "texto B", "texto F", "texto C");
	}

	@Test
	@DisplayName("BH09 todas as notas abaixo do corte devolve vazio, depois de chamar o rerank")
	void deveDevolverVazio_quandoTodasAsNotasFicamAbaixoDoCorte() {
		listas(List.of(trecho("A"), trecho("B")), List.of());
		when(reranker.reordenar(any(String.class), anyList()))
				.thenReturn(List.of(new NotaRelevancia(0, 0.1), new NotaRelevancia(1, 0.49)));

		assertThat(service.buscar(EMPRESA, "pergunta")).isEmpty();

		verify(reranker).reordenar(any(String.class), anyList());
	}

	@Test
	@DisplayName("BH10 manda ao rerank a pergunta e o texto do trecho, e devolve título, seção e texto do candidato")
	void deveEnviarOTextoDoTrechoEMapearOResultado_quandoRerankResponde() {
		String texto = "Política > Frete\n\nEntregamos em 3 dias.";
		Document encontrado = Document.builder().id("A").text(texto)
				.metadata("titulo", "Política").metadata("secao", "Frete").build();
		listas(List.of(encontrado), List.of());
		when(reranker.reordenar(any(String.class), anyList())).thenReturn(List.of(new NotaRelevancia(0, 0.9)));

		List<TrechoEncontrado> trechos = service.buscar(EMPRESA, "Qual o prazo de entrega?");

		verify(reranker).reordenar("Qual o prazo de entrega?", List.of(texto));
		assertThat(trechos).containsExactly(new TrechoEncontrado("Política", "Frete", texto));
	}

	@Test
	@DisplayName("BH11 falha do rerank propaga a mesma exceção")
	void devePropagarAFalhaDoRerank_quandoORerankFalha() {
		listas(List.of(trecho("A")), List.of());
		FalhaRerankException falha = new FalhaRerankException("Falha simulada");
		when(reranker.reordenar(any(String.class), anyList())).thenThrow(falha);

		assertThatThrownBy(() -> service.buscar(EMPRESA, "pergunta")).isSameAs(falha);
	}

	private static Document trecho(String id) {
		return Document.builder().id(id).text("texto " + id)
				.metadata("titulo", "Título " + id).metadata("secao", "Seção " + id).build();
	}

	private static Document doc(String id) {
		return Document.builder().id(id).text("texto " + id).build();
	}

	private void listas(List<Document> vetoriais, List<Document> lexicais) {
		when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(vetoriais);
		when(buscaLexical.buscar(any(UUID.class), any(String.class), anyInt())).thenReturn(lexicais);
	}

	@Test
	@DisplayName("BH03 funde por RRF: o trecho nas duas listas soma os pontos, sobe e entra uma vez")
	void deveFundirPorRrf_quandoTrechoEstaNasDuasListas() {
		Document a = doc("A");
		Document b = doc("B");
		listas(List.of(a, b), List.of(doc("B"), doc("C")));

		List<Document> candidatos = service.candidatos(EMPRESA, "pergunta");

		assertThat(candidatos).extracting(Document::getId).containsExactly("B", "A", "C");
		assertThat(candidatos.get(0)).isSameAs(b);
	}

	@Test
	@DisplayName("BH04 empate de pontos RRF: quem tem melhor posição na lista vetorial vem primeiro")
	void deveDesempatarPelaPosicaoVetorial_quandoPontuacaoRrfEmpata() {
		listas(List.of(doc("A")), List.of(doc("C")));

		assertThat(service.candidatos(EMPRESA, "pergunta")).extracting(Document::getId).containsExactly("A", "C");
	}

	@Test
	@DisplayName("BH04 o rrf-k de 60 faz o trecho nas duas listas passar o que só lidera uma (com k = 0 empataria)")
	void deveSomarOsPontosComORrfKPadrao_quandoTrechoEstaNasDuasListasEOutroLideraUma() {
		listas(List.of(doc("X"), doc("Y")), List.of(doc("Z"), doc("Y")));

		assertThat(service.candidatos(EMPRESA, "pergunta")).extracting(Document::getId)
				.containsExactly("Y", "X", "Z");
	}

	@Test
	@DisplayName("BH05 lista lexical vazia: devolve os vetoriais na ordem vetorial")
	void deveManterOsVetoriais_quandoListaLexicalVazia() {
		listas(List.of(doc("A"), doc("B")), List.of());

		assertThat(service.candidatos(EMPRESA, "pergunta")).extracting(Document::getId).containsExactly("A", "B");
	}
}
