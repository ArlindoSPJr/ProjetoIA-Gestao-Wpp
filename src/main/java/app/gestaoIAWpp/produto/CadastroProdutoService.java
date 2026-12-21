package app.gestaoIAWpp.produto;

import app.gestaoIAWpp.empresa.ConfiguracaoEmpresaService;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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

    private static final Comparator<Produto> POR_NOME = Comparator
            .comparing((Produto p) -> Normalizacao.semAcento(p.getNome()))
            .thenComparing(Produto::getId);

    private final ProdutoRepository produtos;
    private final CategoriaRepository categorias;
    private final ConfiguracaoEmpresaService configuracao;

    CadastroProdutoService(ProdutoRepository produtos, CategoriaRepository categorias,
            ConfiguracaoEmpresaService configuracao) {
        this.produtos = produtos;
        this.categorias = categorias;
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

    /** RN12: o produto da empresa, ativo ou inativo, ou vazio se não existe nela (RN19). */
    public Optional<ProdutoDetalhe> detalhar(UUID empresaId, UUID id) {
        int limite = configuracao.ver(empresaId).limiteEstoqueBaixo();
        return produtos.detalheDaEmpresa(empresaId, id)
                .map(p -> detalhe(p, nomesDeCategoria(empresaId).get(p.getCategoriaId()), limite));
    }

    static List<Variante> ativas(Produto produto) {
        return produto.getVariantes().stream()
                .filter(Variante::isAtivo)
                .sorted(ProdutoService.ORDEM_VARIANTES)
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
        String nome = valores.isEmpty() ? v.getProduto().getNome()
                : valores.stream().map(ValorOpcao::getValor).collect(Collectors.joining(" · "));
        return new VarianteDetalhe(v.getId(), v.getSku(), nome, valores.stream().map(ValorOpcao::getId).toList(),
                v.getPreco(), v.getQuantidadeEstoque(), v.isAtivo(), SituacaoProduto.estoqueBaixo(v, limite));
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
