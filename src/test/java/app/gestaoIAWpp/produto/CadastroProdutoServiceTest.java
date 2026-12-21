package app.gestaoIAWpp.produto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.empresa.ConfiguracaoEmpresa;
import app.gestaoIAWpp.empresa.ConfiguracaoEmpresaService;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;

class CadastroProdutoServiceTest {

    private static final UUID EMPRESA = UUID.randomUUID();

    private final CatalogoTeste catalogo = new CatalogoTeste(EMPRESA);
    private int limiteEstoqueBaixo = 3;

    private CadastroProdutoService service() {
        ProdutoRepository produtos = mock(ProdutoRepository.class);
        when(produtos.catalogoDaEmpresa(EMPRESA)).thenReturn(catalogo.produtos());
        ConfiguracaoEmpresaService configuracao = mock(ConfiguracaoEmpresaService.class);
        when(configuracao.ver(EMPRESA)).thenReturn(new ConfiguracaoEmpresa(limiteEstoqueBaixo));
        return new CadastroProdutoService(produtos, catalogo.categoriaRepository(), mock(VarianteRepository.class),
                configuracao);
    }

    private Produto inativo(String nome) {
        Produto p = new Produto(UUID.randomUUID(), EMPRESA, nome, null, null, false);
        catalogo.produtos().add(p);
        return p;
    }

    private static Variante variante(Produto produto, String sku, String preco, int estoque, boolean ativo,
            ValorOpcao... valores) {
        Variante v = new Variante(UUID.randomUUID(), produto, sku, new BigDecimal(preco), estoque, ativo,
                new LinkedHashSet<>(List.of(valores)));
        produto.adicionarVariante(v);
        return v;
    }

    private ProdutoNaLista unicaLinha() {
        PaginaProdutos pagina = service().listar(EMPRESA, FiltroCatalogo.todos(), 0);
        assertThat(pagina.produtos()).hasSize(1);
        return pagina.produtos().get(0);
    }

    @Test
    @DisplayName("T45 produto inativo é INATIVO mesmo com estoque")
    void deveSerInativo_quandoProdutoInativoComEstoque() {
        Produto p = inativo("Boné");
        variante(p, null, "39.90", 15, true);

        assertThat(unicaLinha().situacao()).isEqualTo(SituacaoProduto.INATIVO);
    }

    @Test
    @DisplayName("T46 produto ativo com todas as variantes ativas zeradas é ESGOTADO, ainda que uma inativa tenha estoque")
    void deveSerEsgotado_quandoTodasAtivasZeradasEInativaComEstoque() {
        Produto p = catalogo.produto("Bermuda", null, null);
        variante(p, null, "89.90", 0, true);
        variante(p, null, "89.90", 0, true);
        variante(p, null, "89.90", 5, false);

        assertThat(unicaLinha().situacao()).isEqualTo(SituacaoProduto.ESGOTADO);
    }

    @Test
    @DisplayName("T47 variante ativa exatamente no limite é ESTOQUE_BAIXO")
    void deveSerEstoqueBaixo_quandoVarianteAtivaNoLimite() {
        Produto p = catalogo.produto("Camisa", null, null);
        variante(p, null, "59.90", 3, true);

        assertThat(unicaLinha().situacao()).isEqualTo(SituacaoProduto.ESTOQUE_BAIXO);
    }

    @Test
    @DisplayName("T47 variante ativa logo acima do limite é EM_ESTOQUE")
    void deveSerEmEstoque_quandoVarianteAtivaAcimaDoLimite() {
        Produto p = catalogo.produto("Camisa", null, null);
        variante(p, null, "59.90", 4, true);

        assertThat(unicaLinha().situacao()).isEqualTo(SituacaoProduto.EM_ESTOQUE);
    }

    @Test
    @DisplayName("T47 variante inativa com pouco estoque não conta para o estoque baixo")
    void deveSerEmEstoque_quandoSoVarianteInativaTemPoucoEstoque() {
        Produto p = catalogo.produto("Camisa", null, null);
        variante(p, null, "59.90", 1, false);
        variante(p, null, "59.90", 10, true);

        assertThat(unicaLinha().situacao()).isEqualTo(SituacaoProduto.EM_ESTOQUE);
    }

    @Test
    @DisplayName("T47 variante ativa zerada ao lado de outra com estoque não é estoque baixo (o limite inferior é 1)")
    void deveSerEmEstoque_quandoVarianteAtivaZeradaEOutraComEstoque() {
        Produto p = catalogo.produto("Camisa", null, null);
        variante(p, null, "59.90", 0, true);
        variante(p, null, "59.90", 10, true);

        assertThat(unicaLinha().situacao()).isEqualTo(SituacaoProduto.EM_ESTOQUE);
    }

    @Test
    @DisplayName("T48 limite 0 desliga o aviso: variante com 1 unidade é EM_ESTOQUE")
    void deveSerEmEstoque_quandoLimiteZeroDesligaOAviso() {
        limiteEstoqueBaixo = 0;
        Produto p = catalogo.produto("Camisa", null, null);
        variante(p, null, "59.90", 1, true);

        assertThat(unicaLinha().situacao()).isEqualTo(SituacaoProduto.EM_ESTOQUE);
    }

    @Test
    @DisplayName("T49 faixa de preço, unidades e variantes ativas contam só as ativas; traz categoria e nomes das opções")
    void deveResumirALinha_quandoPrecosDiferentesComVarianteInativa() {
        Produto p = catalogo.produto("Bermuda Sarja", null, "Calças");
        ValorOpcao[] cor = catalogo.opcao(p, "Cor", 0, "Preta", "Areia");
        ValorOpcao[] tamanho = catalogo.opcao(p, "Tamanho", 1, "M");
        variante(p, null, "89.90", 4, true, cor[0], tamanho[0]);
        variante(p, null, "99.90", 6, true, cor[1], tamanho[0]);
        variante(p, null, "10.00", 100, false, cor[1], tamanho[0]);

        ProdutoNaLista linha = unicaLinha();

        assertThat(linha.nome()).isEqualTo("Bermuda Sarja");
        assertThat(linha.categoria()).isEqualTo("Calças");
        assertThat(linha.opcoes()).containsExactly("Cor", "Tamanho");
        assertThat(linha.variantesAtivas()).isEqualTo(2);
        assertThat(linha.unidades()).isEqualTo(10);
        assertThat(linha.precoMinimo()).isEqualByComparingTo("89.90");
        assertThat(linha.precoMaximo()).isEqualByComparingTo("99.90");
    }

    @Test
    @DisplayName("T49 preços iguais dão o mesmo mínimo e máximo; produto sem categoria tem categoria nula")
    void deveTerPrecoUnicoECategoriaNula_quandoPrecosIguaisESemCategoria() {
        Produto p = catalogo.produto("Boné", null, null);
        variante(p, null, "49.90", 1, true);
        variante(p, null, "49.90", 2, true);

        ProdutoNaLista linha = unicaLinha();

        assertThat(linha.precoMinimo()).isEqualByComparingTo("49.90");
        assertThat(linha.precoMaximo()).isEqualByComparingTo("49.90");
        assertThat(linha.categoria()).isNull();
    }

    @Test
    @DisplayName("T49 sem variante ativa o preço é nulo")
    void deveTerPrecoNulo_quandoNaoHaVarianteAtiva() {
        Produto p = inativo("Boné");
        variante(p, null, "49.90", 1, false);

        ProdutoNaLista linha = unicaLinha();

        assertThat(linha.precoMinimo()).isNull();
        assertThat(linha.precoMaximo()).isNull();
        assertThat(linha.variantesAtivas()).isZero();
        assertThat(linha.unidades()).isZero();
    }

    private List<String> nomes(FiltroCatalogo filtro) {
        return service().listar(EMPRESA, filtro, 0).produtos().stream().map(ProdutoNaLista::nome).toList();
    }

    private static FiltroCatalogo comBusca(String busca) {
        return new FiltroCatalogo(busca, null, false, null);
    }

    @Test
    @DisplayName("T50 a busca ignora acento e maiúsculas no nome do produto")
    void deveAcharPeloNomeSemAcento_quandoBuscaSemAcento() {
        catalogo.produto("Calça Jeans", null, null);
        catalogo.produto("Boné", null, null);

        assertThat(nomes(comBusca("CALCA"))).containsExactly("Calça Jeans");
    }

    @Test
    @DisplayName("T50 a busca acha pelo SKU de qualquer variante, inclusive inativa")
    void deveAcharPeloSku_quandoBuscaParteDoSku() {
        Produto camisa = catalogo.produto("Camisa", null, null);
        variante(camisa, "CB-PRE-M", "59.90", 1, false);
        catalogo.produto("Boné", null, null);

        assertThat(nomes(comBusca("cb-pre"))).containsExactly("Camisa");
    }

    @Test
    @DisplayName("T50 a busca acha pelo valor de opção")
    void deveAcharPeloValorDeOpcao_quandoBuscaValor() {
        Produto bermuda = catalogo.produto("Bermuda", null, null);
        catalogo.opcao(bermuda, "Cor", 0, "Preta", "Areia");
        Produto bone = catalogo.produto("Boné", null, null);
        catalogo.opcao(bone, "Cor", 0, "Azul");

        assertThat(nomes(comBusca("areia"))).containsExactly("Bermuda");
    }

    @Test
    @DisplayName("T50 todas as palavras da busca precisam bater, cada uma em qualquer campo")
    void deveExigirTodasAsPalavras_quandoBuscaTemVariasPalavras() {
        Produto basica = catalogo.produto("Camisa Básica", null, null);
        catalogo.opcao(basica, "Cor", 0, "Preta");
        Produto polo = catalogo.produto("Camisa Polo", null, null);
        catalogo.opcao(polo, "Cor", 0, "Azul");

        assertThat(nomes(comBusca("camisa preta"))).containsExactly("Camisa Básica");
        assertThat(nomes(comBusca("camisa verde"))).isEmpty();
    }

    @Test
    @DisplayName("RN12 a ordem usa o nome normalizado: espaços internos reduzidos a um")
    void deveOrdenarPeloNomeNormalizado_quandoNomeTemEspacosDuplicados() {
        catalogo.produto("Camisa Azul", null, null);
        catalogo.produto("Camisa  Polo", null, null);

        assertThat(nomes(FiltroCatalogo.todos())).containsExactly("Camisa Azul", "Camisa  Polo");
    }

    @Test
    @DisplayName("T50 busca nula, vazia ou só espaços não filtra")
    void deveTrazerTodos_quandoBuscaVazia() {
        catalogo.produto("Camisa", null, null);
        catalogo.produto("Boné", null, null);

        assertThat(nomes(comBusca(null))).hasSize(2);
        assertThat(nomes(comBusca("   "))).hasSize(2);
    }

    @Test
    @DisplayName("T51 filtro de categoria por id traz só os produtos dela")
    void deveTrazerSoDaCategoria_quandoFiltraPorId() {
        catalogo.produto("Camisa", null, "Camisas");
        catalogo.produto("Calça", null, "Calças");
        catalogo.produto("Boné", null, null);

        FiltroCatalogo filtro = new FiltroCatalogo(null, catalogo.idDaCategoria("Camisas"), false, null);

        assertThat(nomes(filtro)).containsExactly("Camisa");
    }

    @Test
    @DisplayName("T51 filtro 'sem categoria' traz só os produtos sem categoria")
    void deveTrazerSoSemCategoria_quandoFiltraSem() {
        catalogo.produto("Camisa", null, "Camisas");
        catalogo.produto("Boné", null, null);

        assertThat(nomes(new FiltroCatalogo(null, null, true, null))).containsExactly("Boné");
    }

    @Test
    @DisplayName("T51 sem filtro de categoria traz todas, com e sem categoria")
    void deveTrazerTodas_quandoSemFiltroDeCategoria() {
        catalogo.produto("Camisa", null, "Camisas");
        catalogo.produto("Boné", null, null);

        assertThat(nomes(FiltroCatalogo.todos())).containsExactlyInAnyOrder("Camisa", "Boné");
    }

    @Test
    @DisplayName("T52 as abas ESGOTADO e ESTOQUE_BAIXO não trazem inativos, que continuam em Todos")
    void deveExcluirInativosDasAbas_quandoFiltraPorSituacao() {
        Produto ativoEsgotado = catalogo.produto("Esgotado ativo", null, null);
        variante(ativoEsgotado, null, "10.00", 0, true);
        Produto inativoEsgotado = inativo("Esgotado inativo");
        variante(inativoEsgotado, null, "10.00", 0, true);
        Produto ativoBaixo = catalogo.produto("Baixo ativo", null, null);
        variante(ativoBaixo, null, "10.00", 2, true);
        Produto inativoBaixo = inativo("Baixo inativo");
        variante(inativoBaixo, null, "10.00", 2, true);

        assertThat(nomes(new FiltroCatalogo(null, null, false, SituacaoProduto.ESGOTADO)))
                .containsExactly("Esgotado ativo");
        assertThat(nomes(new FiltroCatalogo(null, null, false, SituacaoProduto.ESTOQUE_BAIXO)))
                .containsExactly("Baixo ativo");
        assertThat(nomes(FiltroCatalogo.todos())).hasSize(4);
    }

    @Test
    @DisplayName("T51/T50/T52 os filtros se combinam")
    void deveCombinarFiltros_quandoBuscaCategoriaESituacaoJuntas() {
        Produto a = catalogo.produto("Camisa Azul", null, "Camisas");
        variante(a, null, "10.00", 1, true);
        Produto b = catalogo.produto("Camisa Verde", null, "Camisas");
        variante(b, null, "10.00", 50, true);
        Produto c = catalogo.produto("Calça Azul", null, "Calças");
        variante(c, null, "10.00", 1, true);

        FiltroCatalogo filtro = new FiltroCatalogo("azul", catalogo.idDaCategoria("Camisas"), false,
                SituacaoProduto.ESTOQUE_BAIXO);

        assertThat(nomes(filtro)).containsExactly("Camisa Azul");
        assertThat(service().listar(EMPRESA, filtro, 0).totalProdutos()).isEqualTo(1);
    }

    private ProdutoRepository repositorioComDetalhe(Produto produto) {
        ProdutoRepository produtos = mock(ProdutoRepository.class);
        when(produtos.detalheDaEmpresa(EMPRESA, produto.getId())).thenReturn(Optional.of(produto));
        return produtos;
    }

    private CadastroProdutoService serviceCom(ProdutoRepository produtos) {
        ConfiguracaoEmpresaService configuracao = mock(ConfiguracaoEmpresaService.class);
        when(configuracao.ver(EMPRESA)).thenReturn(new ConfiguracaoEmpresa(limiteEstoqueBaixo));
        return new CadastroProdutoService(produtos, catalogo.categoriaRepository(), mock(VarianteRepository.class),
                configuracao);
    }

    @Test
    @DisplayName("RN12 detalhar traz dados, versão, categoria, situação, opções e todas as variantes na ordem das opções")
    void deveDetalharOProduto_quandoExisteNaEmpresa() {
        Produto p = catalogo.produto("Camisa Básica", "Algodão", "Camisas");
        ValorOpcao[] cor = catalogo.opcao(p, "Cor", 0, "Preta", "Branca");
        ValorOpcao[] tamanho = catalogo.opcao(p, "Tamanho", 1, "M", "G");
        Variante brancaG = variante(p, "CB-BRA-G", "59.90", 2, false, cor[1], tamanho[1]);
        Variante pretaM = variante(p, "CB-PRE-M", "49.90", 14, true, cor[0], tamanho[0]);
        variante(p, null, "49.90", 2, true, cor[0], tamanho[1]);

        ProdutoDetalhe d = serviceCom(repositorioComDetalhe(p)).detalhar(EMPRESA, p.getId()).orElseThrow();

        assertThat(d.id()).isEqualTo(p.getId());
        assertThat(d.nome()).isEqualTo("Camisa Básica");
        assertThat(d.descricao()).isEqualTo("Algodão");
        assertThat(d.categoriaId()).isEqualTo(p.getCategoriaId());
        assertThat(d.categoria()).isEqualTo("Camisas");
        assertThat(d.ativo()).isTrue();
        assertThat(d.versao()).isZero();
        assertThat(d.situacao()).isEqualTo(SituacaoProduto.ESTOQUE_BAIXO);
        assertThat(d.unidades()).isEqualTo(16);
        assertThat(d.precoMinimo()).isEqualByComparingTo("49.90");
        assertThat(d.precoMaximo()).isEqualByComparingTo("49.90");
        assertThat(d.opcoes()).extracting(OpcaoDetalhe::nome).containsExactly("Cor", "Tamanho");
        assertThat(d.opcoes().get(0).valores()).extracting(OpcaoDetalhe.Valor::valor).containsExactly("Preta", "Branca");
        assertThat(d.variantes()).extracting(VarianteDetalhe::nome).containsExactly("Preta · M", "Preta · G", "Branca · G");
        VarianteDetalhe primeira = d.variantes().get(0);
        assertThat(primeira.id()).isEqualTo(pretaM.getId());
        assertThat(primeira.sku()).isEqualTo("CB-PRE-M");
        assertThat(primeira.preco()).isEqualByComparingTo("49.90");
        assertThat(primeira.estoque()).isEqualTo(14);
        assertThat(primeira.ativo()).isTrue();
        assertThat(primeira.valorIds()).containsExactly(cor[0].getId(), tamanho[0].getId());
        VarianteDetalhe inativa = d.variantes().get(2);
        assertThat(inativa.id()).isEqualTo(brancaG.getId());
        assertThat(inativa.ativo()).isFalse();
        assertThat(inativa.estoqueBaixo()).as("variante inativa nunca é estoque baixo").isFalse();
        assertThat(primeira.estoqueBaixo()).as("14 acima do limite 3").isFalse();
        assertThat(d.variantes().get(1).estoqueBaixo()).as("ativa com 2, dentro do limite 3").isTrue();
    }

    @Test
    @DisplayName("RN12 detalhar de produto sem opções e sem categoria usa o nome do produto na variante e categoria nula")
    void deveUsarONomeDoProdutoNaVariante_quandoProdutoSemOpcoes() {
        Produto p = inativo("Boné");
        variante(p, null, "39.90", 15, true);

        ProdutoDetalhe d = serviceCom(repositorioComDetalhe(p)).detalhar(EMPRESA, p.getId()).orElseThrow();

        assertThat(d.categoria()).isNull();
        assertThat(d.categoriaId()).isNull();
        assertThat(d.situacao()).isEqualTo(SituacaoProduto.INATIVO);
        assertThat(d.opcoes()).isEmpty();
        assertThat(d.variantes()).extracting(VarianteDetalhe::nome).containsExactly("Boné");
        assertThat(d.variantes().get(0).valorIds()).isEmpty();
    }

    @Test
    @DisplayName("RN19 detalhar de produto que não é da empresa devolve vazio")
    void deveDevolverVazio_quandoProdutoNaoExisteNaEmpresa() {
        UUID id = UUID.randomUUID();
        ProdutoRepository produtos = mock(ProdutoRepository.class);
        when(produtos.detalheDaEmpresa(EMPRESA, id)).thenReturn(Optional.empty());

        assertThat(serviceCom(produtos).detalhar(EMPRESA, id)).isEmpty();
    }

    // ---- Ajustar estoque (RN11) ----

    private record CenarioDeAjuste(Produto produto, Variante pretaM, Variante pretaG, Variante inativa) {
    }

    private CenarioDeAjuste produtoComTresVariantes() {
        Produto p = catalogo.produto("Camisa Básica", null, null);
        ValorOpcao[] cor = catalogo.opcao(p, "Cor", 0, "Preta");
        ValorOpcao[] tamanho = catalogo.opcao(p, "Tamanho", 1, "M", "G", "P");
        // ids em ordem crescente: o serviço grava em ordem de id, e o teste precisa saber qual vem primeiro
        return new CenarioDeAjuste(p,
                varianteComId(1, p, 12, true, cor[0], tamanho[0]),
                varianteComId(2, p, 2, true, cor[0], tamanho[1]),
                varianteComId(3, p, 5, false, cor[0], tamanho[2]));
    }

    private static Variante varianteComId(long id, Produto produto, int estoque, boolean ativo, ValorOpcao... valores) {
        Variante v = new Variante(new UUID(1L, id), produto, null, new BigDecimal("49.90"), estoque, ativo,
                new LinkedHashSet<>(List.of(valores)));
        produto.adicionarVariante(v);
        return v;
    }

    private VarianteRepository ajustesQueGravam() {
        VarianteRepository variantes = mock(VarianteRepository.class);
        when(variantes.ajustarEstoque(any(), anyInt(), anyInt())).thenReturn(1);
        return variantes;
    }

    private CadastroProdutoService serviceDeAjuste(Produto produto, VarianteRepository variantes) {
        ConfiguracaoEmpresaService configuracao = mock(ConfiguracaoEmpresaService.class);
        when(configuracao.ver(EMPRESA)).thenReturn(new ConfiguracaoEmpresa(limiteEstoqueBaixo));
        return new CadastroProdutoService(repositorioComDetalhe(produto), catalogo.categoriaRepository(), variantes,
                configuracao);
    }

    @Test
    @DisplayName("T42 ajustar o estoque de variante inativa grava (o estoque dela continua editável)")
    void deveGravar_quandoVarianteInativa() {
        CenarioDeAjuste c = produtoComTresVariantes();
        VarianteRepository variantes = ajustesQueGravam();

        ProdutoDetalhe detalhe = serviceDeAjuste(c.produto(), variantes).ajustarEstoque(EMPRESA, c.produto().getId(),
                List.of(new AjusteEstoque(c.inativa().getId(), 5, 9)));

        verify(variantes).ajustarEstoque(c.inativa().getId(), 5, 9);
        assertThat(detalhe.id()).isEqualTo(c.produto().getId());
    }

    @Test
    @DisplayName("T40 grava cada variante alterada com o valor visto e o novo")
    void deveGravarCadaAjuste_quandoTodosCoerentes() {
        CenarioDeAjuste c = produtoComTresVariantes();
        VarianteRepository variantes = ajustesQueGravam();

        serviceDeAjuste(c.produto(), variantes).ajustarEstoque(EMPRESA, c.produto().getId(), List.of(
                new AjusteEstoque(c.pretaM().getId(), 12, 20), new AjusteEstoque(c.pretaG().getId(), 2, 0)));

        verify(variantes).ajustarEstoque(c.pretaM().getId(), 12, 20);
        verify(variantes).ajustarEstoque(c.pretaG().getId(), 2, 0);
    }

    @Test
    @DisplayName("RN11 variante mudada no meio dá 409 com o nome e o valor atual, sem tentar as seguintes")
    void deveConflitar_quandoEstoqueDaVarianteMudou() {
        CenarioDeAjuste c = produtoComTresVariantes();
        VarianteRepository variantes = ajustesQueGravam();
        when(variantes.ajustarEstoque(c.pretaM().getId(), 14, 20)).thenReturn(0);
        when(variantes.estoqueAtual(c.pretaM().getId())).thenReturn(Optional.of(13));
        CadastroProdutoService service = serviceDeAjuste(c.produto(), variantes);
        UUID produtoId = c.produto().getId();
        List<AjusteEstoque> ajustes = List.of(new AjusteEstoque(c.pretaM().getId(), 14, 20),
                new AjusteEstoque(c.pretaG().getId(), 2, 3));

        assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, produtoId, ajustes))
                .isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("O estoque de Preta · M mudou enquanto você editava (agora 13).");
        verify(variantes, never()).ajustarEstoque(c.pretaG().getId(), 2, 3);
    }

    @Test
    @DisplayName("RN11 grava sempre em ordem de id, qualquer que seja a ordem da lista (sem deadlock entre dois PUTs)")
    void deveGravarEmOrdemDeId_quandoListaVemEmOutraOrdem() {
        CenarioDeAjuste c = produtoComTresVariantes();
        VarianteRepository variantes = ajustesQueGravam();

        serviceDeAjuste(c.produto(), variantes).ajustarEstoque(EMPRESA, c.produto().getId(), List.of(
                new AjusteEstoque(c.pretaG().getId(), 2, 3), new AjusteEstoque(c.pretaM().getId(), 12, 20)));

        InOrder ordem = inOrder(variantes);
        ordem.verify(variantes).ajustarEstoque(c.pretaM().getId(), 12, 20);
        ordem.verify(variantes).ajustarEstoque(c.pretaG().getId(), 2, 3);
    }

    @Test
    @DisplayName("RN11 variante apagada no meio da gravação responde 404")
    void deveResponderNaoEncontrada_quandoVarianteSumiuNoMeio() {
        CenarioDeAjuste c = produtoComTresVariantes();
        VarianteRepository variantes = ajustesQueGravam();
        when(variantes.ajustarEstoque(c.pretaM().getId(), 12, 20)).thenReturn(0);
        when(variantes.estoqueAtual(c.pretaM().getId())).thenReturn(Optional.empty());
        CadastroProdutoService service = serviceDeAjuste(c.produto(), variantes);
        UUID produtoId = c.produto().getId();
        List<AjusteEstoque> ajustes = List.of(new AjusteEstoque(c.pretaM().getId(), 12, 20));

        assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, produtoId, ajustes))
                .isInstanceOf(VarianteNaoEncontradaException.class);
    }

    @Test
    @DisplayName("T43 lista vazia é 400")
    void deveRecusar_quandoListaVazia() {
        CenarioDeAjuste c = produtoComTresVariantes();
        VarianteRepository variantes = ajustesQueGravam();
        CadastroProdutoService service = serviceDeAjuste(c.produto(), variantes);
        UUID produtoId = c.produto().getId();

        assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, produtoId, List.of()))
                .isInstanceOf(CadastroInvalidoException.class);
        verify(variantes, never()).ajustarEstoque(any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("T43 a mesma variante duas vezes é 400, sem gravar nada")
    void deveRecusar_quandoVarianteRepetida() {
        CenarioDeAjuste c = produtoComTresVariantes();
        VarianteRepository variantes = ajustesQueGravam();
        CadastroProdutoService service = serviceDeAjuste(c.produto(), variantes);
        UUID produtoId = c.produto().getId();
        List<AjusteEstoque> ajustes = List.of(new AjusteEstoque(c.pretaM().getId(), 12, 20),
                new AjusteEstoque(c.pretaM().getId(), 12, 30));

        assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, produtoId, ajustes))
                .isInstanceOf(CadastroInvalidoException.class);
        verify(variantes, never()).ajustarEstoque(any(), anyInt(), anyInt());
    }

    @ParameterizedTest(name = "T43 estoque novo {0} é {1}")
    @CsvSource({ "-1, 400", "0, aceito", "99999, aceito", "100000, 400" })
    @DisplayName("T43 limites do estoque novo: 0 a 99.999")
    void deveValidarAFaixaDoEstoqueNovo(int novo, String resultado) {
        CenarioDeAjuste c = produtoComTresVariantes();
        VarianteRepository variantes = ajustesQueGravam();
        CadastroProdutoService service = serviceDeAjuste(c.produto(), variantes);
        UUID produtoId = c.produto().getId();
        List<AjusteEstoque> ajustes = List.of(new AjusteEstoque(c.pretaM().getId(), 12, novo));

        if (resultado.equals("400")) {
            assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, produtoId, ajustes))
                    .isInstanceOf(CadastroInvalidoException.class);
        } else {
            service.ajustarEstoque(EMPRESA, produtoId, ajustes);
            verify(variantes).ajustarEstoque(c.pretaM().getId(), 12, novo);
        }
    }

    @Test
    @DisplayName("T43 ajuste sem variante, sem estoque visto ou sem estoque novo é 400")
    void deveRecusar_quandoAjusteIncompleto() {
        CenarioDeAjuste c = produtoComTresVariantes();
        CadastroProdutoService service = serviceDeAjuste(c.produto(), ajustesQueGravam());
        UUID produtoId = c.produto().getId();
        UUID variante = c.pretaM().getId();

        assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, produtoId, Arrays.asList((AjusteEstoque) null)))
                .isInstanceOf(CadastroInvalidoException.class);
        assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, produtoId,
                List.of(new AjusteEstoque(null, 12, 20)))).isInstanceOf(CadastroInvalidoException.class);
        assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, produtoId,
                List.of(new AjusteEstoque(variante, null, 20)))).isInstanceOf(CadastroInvalidoException.class);
        assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, produtoId,
                List.of(new AjusteEstoque(variante, 12, null)))).isInstanceOf(CadastroInvalidoException.class);
    }

    @Test
    @DisplayName("T44 variante de outro produto responde 404, sem gravar nem as outras")
    void deveResponderNaoEncontrada_quandoVarianteNaoEDoProduto() {
        CenarioDeAjuste c = produtoComTresVariantes();
        Produto outro = catalogo.produto("Outro", null, null);
        Variante alheia = variante(outro, null, "10.00", 4, true);
        VarianteRepository variantes = ajustesQueGravam();
        CadastroProdutoService service = serviceDeAjuste(c.produto(), variantes);
        UUID produtoId = c.produto().getId();
        List<AjusteEstoque> ajustes = List.of(new AjusteEstoque(c.pretaM().getId(), 12, 20),
                new AjusteEstoque(alheia.getId(), 4, 5));

        assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, produtoId, ajustes))
                .isInstanceOf(VarianteNaoEncontradaException.class);
        verify(variantes, never()).ajustarEstoque(any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("T44 produto inexistente ou de outra empresa responde 404")
    void deveResponderNaoEncontrado_quandoProdutoNaoEDaEmpresa() {
        ProdutoRepository produtos = mock(ProdutoRepository.class);
        UUID id = UUID.randomUUID();
        when(produtos.detalheDaEmpresa(EMPRESA, id)).thenReturn(Optional.empty());
        ConfiguracaoEmpresaService configuracao = mock(ConfiguracaoEmpresaService.class);
        CadastroProdutoService service = new CadastroProdutoService(produtos, catalogo.categoriaRepository(),
                ajustesQueGravam(), configuracao);
        List<AjusteEstoque> ajustes = List.of(new AjusteEstoque(UUID.randomUUID(), 1, 2));

        assertThatThrownBy(() -> service.ajustarEstoque(EMPRESA, id, ajustes))
                .isInstanceOf(ProdutoNaoEncontradoException.class);
    }
}
