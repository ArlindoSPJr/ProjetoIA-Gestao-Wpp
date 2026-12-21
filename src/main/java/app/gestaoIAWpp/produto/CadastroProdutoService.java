package app.gestaoIAWpp.produto;

import app.gestaoIAWpp.empresa.ConfiguracaoEmpresaService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * O catálogo da gestão (RN12, RN13): produtos ativos e inativos da empresa, separado do {@link ProdutoService} do bot,
 * que só enxerga o que está à venda (D04). Roda em Java sobre os produtos da empresa, como a busca do bot: o tamanho do
 * catálogo atual comporta, e a paginação é feita aqui.
 */
@Service
@Transactional(readOnly = true)
public class CadastroProdutoService {

    static final int TAMANHO_DA_PAGINA = 10;
    static final int ESTOQUE_MAXIMO = 99_999;

    private static final Comparator<Produto> POR_NOME = Comparator
            .comparing((Produto p) -> Normalizacao.chave(p.getNome()))
            .thenComparing(Produto::getId);

    private final ProdutoRepository produtos;
    private final CategoriaRepository categorias;
    private final VarianteRepository variantes;
    private final ConfiguracaoEmpresaService configuracao;

    CadastroProdutoService(ProdutoRepository produtos, CategoriaRepository categorias, VarianteRepository variantes,
            ConfiguracaoEmpresaService configuracao) {
        this.produtos = produtos;
        this.categorias = categorias;
        this.variantes = variantes;
        this.configuracao = configuracao;
    }

    /**
     * RN12: a página (a partir de 0, 10 por página) dos produtos da empresa que passam pelo filtro, pelo nome sem
     * acento e depois pelo id; página além do fim é lista vazia com o total. Quem chama garante {@code pagina >= 0}.
     */
    public PaginaProdutos listar(UUID empresaId, FiltroCatalogo filtro, int pagina) {
        int limite = configuracao.ver(empresaId).limiteEstoqueBaixo();
        Map<UUID, String> nomesDeCategoria = nomesDeCategoria(empresaId);
        List<String> palavras = palavras(filtro.busca());
        List<ProdutoNaLista> linhas = produtos.catalogoDaEmpresa(empresaId).stream()
                .sorted(POR_NOME)
                .filter(p -> daCategoria(p, filtro))
                .filter(p -> bateComABusca(p, palavras))
                .map(p -> naLista(p, nomesDeCategoria.get(p.getCategoriaId()), limite))
                .filter(linha -> filtro.situacao() == null || linha.situacao() == filtro.situacao())
                .toList();
        long inicio = (long) pagina * TAMANHO_DA_PAGINA;
        List<ProdutoNaLista> daPagina = inicio >= linhas.size() ? List.of()
                : linhas.subList((int) inicio, (int) Math.min(inicio + TAMANHO_DA_PAGINA, linhas.size()));
        return new PaginaProdutos(daPagina, pagina, linhas.size());
    }

    /**
     * RN03 a RN06: valida o formulário (400), confere a categoria da empresa (400) e o SKU na empresa (409) e grava o
     * produto, as opções, os valores e as variantes numa transação. O detalhe devolvido vem do que foi gravado.
     */
    @Transactional
    public ProdutoDetalhe criar(UUID empresaId, ProdutoForm formulario) {
        ProdutoForm form = ValidacaoProduto.validar(formulario);
        String categoria = nomeDaCategoria(empresaId, form.categoriaId());
        conferirSkus(empresaId, form);
        Produto produto = gravar(empresaId, form);
        return detalhe(produto, categoria, configuracao.ver(empresaId).limiteEstoqueBaixo());
    }

    /** RN03: o nome da categoria da empresa (nulo sem categoria), com a linha travada até o commit; inexistente é 400. */
    private String nomeDaCategoria(UUID empresaId, UUID categoriaId) {
        if (categoriaId == null) {
            return null;
        }
        return categorias.nomeTravandoParaProduto(empresaId, categoriaId)
                .orElseThrow(() -> new CadastroInvalidoException("Categoria não encontrada."));
    }

    /** RN06: o SKU é único na empresa (comparação normalizada), entre as variantes gravadas e as do próprio formulário. */
    private void conferirSkus(UUID empresaId, ProdutoForm form) {
        Map<String, String> donos = new HashMap<>();
        variantes.comSkuDaEmpresa(empresaId)
                .forEach(v -> donos.put(Normalizacao.chave(v.getSku()), nomeDaVariante(v)));
        for (VarianteForm variante : form.variantes()) {
            if (variante.sku() == null) {
                continue;
            }
            String dono = donos.putIfAbsent(Normalizacao.chave(variante.sku()), nomeDaVariante(variante));
            if (dono != null) {
                throw new ConflitoNoCadastroException("O SKU " + variante.sku() + " já é usado por " + dono + ".");
            }
        }
    }

    /** Só há duas variantes no formulário com opções, então o nome é sempre os valores escolhidos. */
    private static String nomeDaVariante(VarianteForm variante) {
        return String.join(" · ", variante.valores());
    }

    /**
     * Monta o grafo (produto, opções com os valores, variantes) e o grava de uma vez: o {@code save} do produto persiste
     * as coleções em cascata, e os ids são gerados pelo JPA.
     */
    private Produto gravar(UUID empresaId, ProdutoForm form) {
        Produto produto = new Produto(empresaId, form.nome(), form.descricao(), form.categoriaId(), form.ativo());
        List<Map<String, ValorOpcao>> valoresPorOpcao = new ArrayList<>();
        for (int i = 0; i < form.opcoes().size(); i++) {
            valoresPorOpcao.add(montarOpcao(produto, form.opcoes().get(i), i));
        }
        for (VarianteForm formulario : form.variantes()) {
            Set<ValorOpcao> valores = new LinkedHashSet<>();
            for (int i = 0; i < valoresPorOpcao.size(); i++) {
                valores.add(valoresPorOpcao.get(i).get(formulario.valores().get(i)));
            }
            produto.adicionarVariante(new Variante(produto, formulario.sku(), formulario.preco(), formulario.estoque(),
                    formulario.ativo(), valores));
        }
        return produtos.save(produto);
    }

    /** Liga a opção e os valores dela ao produto; devolve cada valor pelo seu texto. */
    private static Map<String, ValorOpcao> montarOpcao(Produto produto, OpcaoForm formulario, int posicao) {
        Opcao opcao = new Opcao(produto, formulario.nome(), posicao);
        produto.adicionarOpcao(opcao);
        Map<String, ValorOpcao> valores = new HashMap<>();
        for (int i = 0; i < formulario.valores().size(); i++) {
            ValorOpcao valor = new ValorOpcao(opcao, formulario.valores().get(i), i);
            opcao.adicionarValor(valor);
            valores.put(valor.getValor(), valor);
        }
        return valores;
    }

    /** RN12: o produto da empresa, ativo ou inativo, ou vazio se não existe nela (RN19). */
    public Optional<ProdutoDetalhe> detalhar(UUID empresaId, UUID id) {
        int limite = configuracao.ver(empresaId).limiteEstoqueBaixo();
        return produtos.detalheDaEmpresa(empresaId, id)
                .map(p -> detalhe(p, nomesDeCategoria(empresaId).get(p.getCategoriaId()), limite));
    }

    /**
     * RN11: tudo ou nada. Cada ajuste grava só se o estoque da variante ainda é o que o atendente viu (D06); o primeiro
     * que não bate desfaz a transação inteira com 409 (nome e valor atual). Produto ou variante que não é da empresa é
     * 404 (RN19); lista vazia, variante repetida, campo faltando ou estoque fora de 0 a 99.999 é 400. Não muda a
     * versão do produto (RN10).
     */
    @Transactional
    public ProdutoDetalhe ajustarEstoque(UUID empresaId, UUID id, List<AjusteEstoque> ajustes) {
        Produto produto = produtos.detalheDaEmpresa(empresaId, id).orElseThrow(ProdutoNaoEncontradoException::new);
        Map<UUID, Variante> doProduto = produto.getVariantes().stream()
                .collect(Collectors.toMap(Variante::getId, Function.identity()));
        validarAjustes(ajustes, doProduto.keySet());
        // sempre na mesma ordem: dois ajustes simultâneos do mesmo produto não se travam um ao outro (deadlock)
        ajustes.stream()
                .sorted(Comparator.comparing(AjusteEstoque::varianteId))
                .forEach(ajuste -> gravar(doProduto.get(ajuste.varianteId()), ajuste));
        // cada UPDATE limpou o contexto de persistência: a leitura abaixo traz o estoque novo
        int limite = configuracao.ver(empresaId).limiteEstoqueBaixo();
        return produtos.detalheDaEmpresa(empresaId, id)
                .map(p -> detalhe(p, nomesDeCategoria(empresaId).get(p.getCategoriaId()), limite))
                .orElseThrow(ProdutoNaoEncontradoException::new);
    }

    /** Ordem das checagens: estrutura (400), variante que não é do produto (404), faixa do estoque novo (400). */
    private static void validarAjustes(List<AjusteEstoque> ajustes, Set<UUID> variantesDoProduto) {
        validarEstrutura(ajustes);
        if (!variantesDoProduto.containsAll(ajustes.stream().map(AjusteEstoque::varianteId).toList())) {
            throw new VarianteNaoEncontradaException();
        }
        if (ajustes.stream().anyMatch(a -> a.estoqueNovo() < 0 || a.estoqueNovo() > ESTOQUE_MAXIMO)) {
            throw new CadastroInvalidoException("O estoque deve ficar entre 0 e " + ESTOQUE_MAXIMO + ".");
        }
    }

    private static void validarEstrutura(List<AjusteEstoque> ajustes) {
        if (ajustes == null || ajustes.isEmpty()) {
            throw new CadastroInvalidoException("Informe pelo menos uma variante para ajustar.");
        }
        if (ajustes.stream().anyMatch(CadastroProdutoService::incompleto)) {
            throw new CadastroInvalidoException("Informe a variante, o estoque visto e o estoque novo.");
        }
        if (ajustes.stream().map(AjusteEstoque::varianteId).distinct().count() != ajustes.size()) {
            throw new CadastroInvalidoException("A mesma variante foi informada mais de uma vez.");
        }
    }

    private static boolean incompleto(AjusteEstoque ajuste) {
        return ajuste == null || ajuste.varianteId() == null || ajuste.estoqueAnterior() == null
                || ajuste.estoqueNovo() == null;
    }

    private void gravar(Variante variante, AjusteEstoque ajuste) {
        if (variantes.ajustarEstoque(variante.getId(), ajuste.estoqueAnterior(), ajuste.estoqueNovo()) > 0) {
            return;
        }
        int atual = variantes.estoqueAtual(variante.getId()).orElseThrow(VarianteNaoEncontradaException::new);
        throw new ConflitoNoCadastroException(
                "O estoque de " + nomeDaVariante(variante) + " mudou enquanto você editava (agora " + atual + ").");
    }

    static List<Variante> ativas(Produto produto) {
        return produto.getVariantes().stream()
                .filter(Variante::isAtivo)
                .toList();
    }

    private static boolean daCategoria(Produto p, FiltroCatalogo filtro) {
        if (filtro.semCategoria()) {
            return p.getCategoriaId() == null;
        }
        return filtro.categoriaId() == null || filtro.categoriaId().equals(p.getCategoriaId());
    }

    private static List<String> palavras(String busca) {
        String normalizada = Normalizacao.semAcento(busca);
        return normalizada.isEmpty() ? List.of() : List.of(normalizada.split("\\s+"));
    }

    /**
     * RN12: cada palavra da busca (sem acento nem maiúsculas) precisa estar no nome do produto, no SKU de alguma
     * variante (ativa ou não) ou no valor de alguma opção; palavras diferentes podem bater em campos diferentes.
     */
    private static boolean bateComABusca(Produto p, List<String> palavras) {
        if (palavras.isEmpty()) {
            return true;
        }
        String texto = Stream.of(
                Stream.of(p.getNome()),
                p.getVariantes().stream().map(Variante::getSku),
                p.getOpcoes().stream().flatMap(o -> o.getValores().stream()).map(ValorOpcao::getValor))
                .flatMap(campos -> campos)
                .map(Normalizacao::semAcento)
                .collect(Collectors.joining(" "));
        return palavras.stream().allMatch(texto::contains);
    }

    private Map<UUID, String> nomesDeCategoria(UUID empresaId) {
        return categorias.findByEmpresaId(empresaId).stream()
                .collect(Collectors.toMap(Categoria::getId, Categoria::getNome));
    }

    private static ProdutoNaLista naLista(Produto p, String categoria, int limite) {
        Resumo r = Resumo.de(p);
        List<String> opcoes = opcoesOrdenadas(p).stream().map(Opcao::getNome).toList();
        return new ProdutoNaLista(p.getId(), p.getNome(), categoria, opcoes, r.variantesAtivas(), r.unidades(),
                r.precoMinimo(), r.precoMaximo(), SituacaoProduto.de(p, limite));
    }

    private static ProdutoDetalhe detalhe(Produto p, String categoria, int limite) {
        Resumo r = Resumo.de(p);
        List<OpcaoDetalhe> opcoes = opcoesOrdenadas(p).stream().map(CadastroProdutoService::opcaoDetalhe).toList();
        List<VarianteDetalhe> variantes = p.getVariantes().stream()
                .sorted(ProdutoService.ORDEM_VARIANTES)
                .map(v -> varianteDetalhe(v, limite))
                .toList();
        return new ProdutoDetalhe(p.getId(), p.getNome(), p.getDescricao(), p.getCategoriaId(), categoria, p.isAtivo(),
                p.getVersao(), SituacaoProduto.de(p, limite), r.unidades(), r.precoMinimo(), r.precoMaximo(), opcoes,
                variantes);
    }

    private static List<Opcao> opcoesOrdenadas(Produto p) {
        return p.getOpcoes().stream().sorted(Comparator.comparingInt(Opcao::getPosicao)).toList();
    }

    private static OpcaoDetalhe opcaoDetalhe(Opcao o) {
        List<OpcaoDetalhe.Valor> valores = o.getValores().stream()
                .sorted(Comparator.comparingInt(ValorOpcao::getPosicao))
                .map(v -> new OpcaoDetalhe.Valor(v.getId(), v.getValor()))
                .toList();
        return new OpcaoDetalhe(o.getId(), o.getNome(), valores);
    }

    private static VarianteDetalhe varianteDetalhe(Variante v, int limite) {
        List<ValorOpcao> valores = v.valoresOrdenados();
        return new VarianteDetalhe(v.getId(), v.getSku(), nomeDaVariante(v),
                valores.stream().map(ValorOpcao::getId).toList(), v.getPreco(), v.getQuantidadeEstoque(), v.isAtivo(),
                SituacaoProduto.estoqueBaixo(v, limite));
    }

    /** {@code "Preta · M"}: os valores na ordem das opções, ou o nome do produto se ele não tem opções. */
    private static String nomeDaVariante(Variante v) {
        List<ValorOpcao> valores = v.valoresOrdenados();
        return valores.isEmpty() ? v.getProduto().getNome()
                : valores.stream().map(ValorOpcao::getValor).collect(Collectors.joining(" · "));
    }

    /** O que a linha e o painel mostram das variantes ativas (RN13). */
    private record Resumo(int variantesAtivas, int unidades, BigDecimal precoMinimo, BigDecimal precoMaximo) {

        static Resumo de(Produto p) {
            List<Variante> ativas = ativas(p);
            return new Resumo(ativas.size(),
                    ativas.stream().mapToInt(Variante::getQuantidadeEstoque).sum(),
                    ativas.stream().map(Variante::getPreco).min(Comparator.naturalOrder()).orElse(null),
                    ativas.stream().map(Variante::getPreco).max(Comparator.naturalOrder()).orElse(null));
        }
    }
}
