package app.gestaoIAWpp.produto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.empresa.ConfiguracaoEmpresa;
import app.gestaoIAWpp.empresa.ConfiguracaoEmpresaService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

/** {@code CadastroProdutoService.criar} (RN03 a RN06): as regras de formato do formulário e o que é gravado. */
class CriarProdutoServiceTest {

    private static final UUID EMPRESA = UUID.randomUUID();

    private final CatalogoTeste catalogo = new CatalogoTeste(EMPRESA);
    private final ProdutoRepository produtos = repositorioQueGeraIds();
    private final VarianteRepository variantes = mock(VarianteRepository.class);

    /** Faz o {@code save} como o JPA: dá id ao produto e a tudo que ele grava em cascata, e devolve o mesmo objeto. */
    private static ProdutoRepository repositorioQueGeraIds() {
        ProdutoRepository repo = mock(ProdutoRepository.class);
        when(repo.save(any(Produto.class))).thenAnswer(chamada -> {
            Produto produto = chamada.getArgument(0);
            CatalogoTeste.comId(produto, UUID.randomUUID());
            produto.getOpcoes().forEach(opcao -> {
                CatalogoTeste.comId(opcao, UUID.randomUUID());
                opcao.getValores().forEach(valor -> CatalogoTeste.comId(valor, UUID.randomUUID()));
            });
            produto.getVariantes().forEach(variante -> CatalogoTeste.comId(variante, UUID.randomUUID()));
            return produto;
        });
        return repo;
    }

    private CadastroProdutoService service() {
        ConfiguracaoEmpresaService configuracao = mock(ConfiguracaoEmpresaService.class);
        when(configuracao.ver(EMPRESA)).thenReturn(new ConfiguracaoEmpresa(3));
        return new CadastroProdutoService(produtos, catalogo.categoriaRepository(), variantes, configuracao);
    }

    private static OpcaoForm opcao(String nome, String... valores) {
        return new OpcaoForm(nome, Arrays.asList(valores));
    }

    private static VarianteForm variante(String preco, int estoque, String... valores) {
        return new VarianteForm(null, new BigDecimal(preco), estoque, true, Arrays.asList(valores));
    }

    private static VarianteForm comSku(String sku, String preco, int estoque, String... valores) {
        return new VarianteForm(sku, new BigDecimal(preco), estoque, true, Arrays.asList(valores));
    }

    private static ProdutoForm form(String nome, List<OpcaoForm> opcoes, VarianteForm... variantes) {
        return new ProdutoForm(nome, null, null, true, opcoes, Arrays.asList(variantes));
    }

    private static ProdutoForm simples(String nome) {
        return form(nome, List.of(), variante("49.90", 20));
    }

    private static ProdutoForm simplesCom(VarianteForm variante) {
        return form("Regata", List.of(), variante);
    }

    private ProdutoDetalhe criar(ProdutoForm form) {
        return service().criar(EMPRESA, form);
    }

    /** Recusa com 400 e a mensagem dada, sem gravar nada além do que o teste já tinha gravado. */
    private void recusa(ProdutoForm form, String mensagem) {
        int antes = gravados().size();
        assertThatThrownBy(() -> criar(form)).isInstanceOf(CadastroInvalidoException.class).hasMessage(mensagem);
        assertThat(gravados()).hasSize(antes);
    }

    private List<Produto> gravados() {
        ArgumentCaptor<Produto> captor = ArgumentCaptor.forClass(Produto.class);
        verify(produtos, atLeast(0)).save(captor.capture());
        return captor.getAllValues();
    }

    @Test
    @DisplayName("T12 produto sem opção com uma variante é criado com versão 0 e EM_ESTOQUE")
    void deveCriarProdutoSimples_quandoUmaVarianteSemOpcao() {
        ProdutoDetalhe detalhe = criar(simples("Regata Dry Fit"));

        assertThat(detalhe.nome()).isEqualTo("Regata Dry Fit");
        assertThat(detalhe.versao()).isZero();
        assertThat(detalhe.situacao()).isEqualTo(SituacaoProduto.EM_ESTOQUE);
        assertThat(detalhe.unidades()).isEqualTo(20);
        assertThat(detalhe.precoMinimo()).isEqualByComparingTo("49.90");
        assertThat(detalhe.ativo()).isTrue();
        assertThat(detalhe.variantes()).singleElement().satisfies(v -> {
            assertThat(v.nome()).isEqualTo("Regata Dry Fit");
            assertThat(v.estoque()).isEqualTo(20);
        });
        assertThat(gravados()).singleElement().satisfies(p -> {
            assertThat(p.getId()).isEqualTo(detalhe.id());
            assertThat(p.getEmpresaId()).isEqualTo(EMPRESA);
            assertThat(p.getOpcoes()).isEmpty();
            assertThat(p.getVariantes()).singleElement().satisfies(v -> assertThat(v.getQuantidadeEstoque()).isEqualTo(20));
        });
    }

    @Test
    @DisplayName("T12 grava produto, opções, valores e variantes de uma vez, com os valores ligados às variantes")
    void deveGravarOGrafoDeUmaVez_quandoProdutoComOpcoes() {
        ProdutoDetalhe detalhe = criar(form("Camisa", List.of(opcao("Cor", "Preta", "Branca"), opcao("Tamanho", "M")),
                variante("59.90", 5, "Preta", "M"), variante("59.90", 7, "Branca", "M")));

        assertThat(gravados()).singleElement().satisfies(p -> {
            assertThat(p.getOpcoes()).extracting(Opcao::getNome).containsExactlyInAnyOrder("Cor", "Tamanho");
            assertThat(p.getOpcoes()).flatExtracting(Opcao::getValores).extracting(ValorOpcao::getValor)
                    .containsExactlyInAnyOrder("Preta", "Branca", "M");
            assertThat(p.getVariantes()).allSatisfy(v -> assertThat(v.getValores()).hasSize(2));
        });
        assertThat(detalhe.opcoes()).extracting(OpcaoDetalhe::nome).containsExactly("Cor", "Tamanho");
        assertThat(detalhe.variantes()).extracting(VarianteDetalhe::nome).containsExactlyInAnyOrder("Preta · M",
                "Branca · M");
        assertThat(detalhe.unidades()).isEqualTo(12);
    }

    @Test
    @DisplayName("T13 nome só com espaços é recusado")
    void deveRecusar_quandoNomeVazio() {
        recusa(simples("   "), "O nome do produto é obrigatório.");
    }

    @Test
    @DisplayName("T13 nome nulo é recusado")
    void deveRecusar_quandoNomeNulo() {
        recusa(simples(null), "O nome do produto é obrigatório.");
    }

    @Test
    @DisplayName("T13 nome com 120 caracteres é aceito (sem os espaços das pontas) e com 121 é recusado")
    void deveAceitar120EmRecusar121_quandoNomeDoProduto() {
        assertThat(criar(simples("  " + "a".repeat(120) + " ")).nome()).hasSize(120);
        recusa(simples("a".repeat(121)), "O nome do produto deve ter até 120 caracteres.");
    }

    @Test
    @DisplayName("RN04 descrição com 2.000 caracteres é aceita, vazia vira nula e com 2.001 é recusada")
    void deveValidarADescricao_quandoLimiteEVazia() {
        assertThat(criar(new ProdutoForm("A", "d".repeat(2000), null, true, List.of(), List.of(variante("1", 1))))
                .descricao()).hasSize(2000);
        assertThat(criar(new ProdutoForm("A", "   ", null, true, List.of(), List.of(variante("1", 1)))).descricao())
                .isNull();
        recusa(new ProdutoForm("A", "d".repeat(2001), null, true, List.of(), List.of(variante("1", 1))),
                "A descrição deve ter até 2000 caracteres.");
    }

    @Test
    @DisplayName("T14 produto ativo com todas as variantes inativas é recusado")
    void deveRecusar_quandoProdutoAtivoSemVarianteAtiva() {
        ProdutoForm form = new ProdutoForm("A", null, null, true, List.of(),
                List.of(new VarianteForm(null, new BigDecimal("1"), 1, false, List.of())));

        recusa(form, "Um produto ativo precisa de pelo menos uma variante ativa.");
    }

    @Test
    @DisplayName("T14 produto inativo com todas as variantes inativas é aceito")
    void deveAceitar_quandoProdutoInativoSemVarianteAtiva() {
        ProdutoForm form = new ProdutoForm("A", null, null, false, List.of(),
                List.of(new VarianteForm(null, new BigDecimal("1"), 1, false, List.of())));

        ProdutoDetalhe detalhe = criar(form);

        assertThat(detalhe.ativo()).isFalse();
        assertThat(detalhe.situacao()).isEqualTo(SituacaoProduto.INATIVO);
    }

    @Test
    @DisplayName("T14 ativo ausente vale verdadeiro e variante ativa ausente também")
    void deveAssumirAtivo_quandoCampoAusente() {
        ProdutoForm form = new ProdutoForm("A", null, null, null, List.of(),
                List.of(new VarianteForm(null, new BigDecimal("1"), 1, null, List.of())));

        assertThat(criar(form).ativo()).isTrue();
    }

    @Test
    @DisplayName("T15 categoria que não existe na empresa é recusada")
    void deveRecusar_quandoCategoriaNaoExisteNaEmpresa() {
        ProdutoForm form = new ProdutoForm("A", null, UUID.randomUUID(), true, List.of(), List.of(variante("1", 1)));

        recusa(form, "Categoria não encontrada.");
    }

    @Test
    @DisplayName("T16 produto sem categoria é aceito, com categoria nula")
    void deveAceitar_quandoSemCategoria() {
        ProdutoDetalhe detalhe = criar(simples("A"));

        assertThat(detalhe.categoriaId()).isNull();
        assertThat(detalhe.categoria()).isNull();
    }

    @Test
    @DisplayName("RN03 categoria da empresa fica no produto com o nome dela")
    void deveLigarACategoria_quandoDaEmpresa() {
        UUID camisas = catalogo.idDaCategoria("Camisas");
        ProdutoForm form = new ProdutoForm("A", null, camisas, true, List.of(), List.of(variante("1", 1)));

        ProdutoDetalhe detalhe = criar(form);

        assertThat(detalhe.categoriaId()).isEqualTo(camisas);
        assertThat(detalhe.categoria()).isEqualTo("Camisas");
    }

    @Test
    @DisplayName("T17 três opções são aceitas e a quarta é recusada")
    void deveAceitar3EmRecusar4_quandoOpcoes() {
        List<OpcaoForm> tres = List.of(opcao("A", "1"), opcao("B", "1"), opcao("C", "1"));
        assertThat(criar(form("P", tres, variante("1", 1, "1", "1", "1"))).opcoes()).hasSize(3);

        List<OpcaoForm> quatro = List.of(opcao("A", "1"), opcao("B", "1"), opcao("C", "1"), opcao("D", "1"));
        recusa(form("P", quatro, variante("1", 1, "1", "1", "1", "1")), "Um produto tem no máximo 3 opções.");
    }

    @Test
    @DisplayName("T18 opção sem valor é recusada, com 20 valores é aceita e com 21 é recusada")
    void deveValidarAQuantidadeDeValores_quandoOpcao() {
        recusa(form("P", List.of(opcao("Cor")), variante("1", 1, "x")), "A opção Cor precisa de pelo menos um valor.");

        assertThat(criar(porValores(20)).variantes()).hasSize(20);
        recusa(porValores(21), "Cada opção tem no máximo 20 valores.");
    }

    private static ProdutoForm porValores(int quantidade) {
        List<String> valores = IntStream.rangeClosed(1, quantidade).mapToObj(i -> "v" + i).toList();
        VarianteForm[] variantes = valores.stream().map(v -> variante("1", 1, v)).toArray(VarianteForm[]::new);
        return form("P", List.of(new OpcaoForm("Cor", valores)), variantes);
    }

    @Test
    @DisplayName("T19 nome de opção repetido, mesmo em outra caixa, é recusado")
    void deveRecusar_quandoNomeDeOpcaoRepetido() {
        recusa(form("P", List.of(opcao("Cor", "a"), opcao("cor", "b")), variante("1", 1, "a", "b")),
                "A opção cor está repetida.");
    }

    @Test
    @DisplayName("T19 valor repetido na mesma opção, mesmo em outra caixa, é recusado")
    void deveRecusar_quandoValorRepetidoNaOpcao() {
        recusa(form("P", List.of(opcao("Tamanho", "P", "p")), variante("1", 1, "P")),
                "O valor p está repetido na opção Tamanho.");
    }

    @Test
    @DisplayName("T19 o mesmo valor em opções diferentes é aceito")
    void deveAceitar_quandoMesmoValorEmOpcoesDiferentes() {
        assertThat(criar(form("P", List.of(opcao("Cor", "Azul"), opcao("Detalhe", "Azul")),
                variante("1", 1, "Azul", "Azul"))).variantes()).hasSize(1);
    }

    @ParameterizedTest(name = "[{index}] nome ou valor \"{0}\"")
    @CsvSource(value = { "'', Informe o nome da opção.", "'   ', Informe o nome da opção." })
    @DisplayName("RN05 nome de opção vazio é recusado")
    void deveRecusar_quandoNomeDeOpcaoVazio(String nome, String mensagem) {
        recusa(form("P", List.of(opcao(nome, "a")), variante("1", 1, "a")), mensagem);
    }

    @Test
    @DisplayName("RN05 valor de opção vazio é recusado")
    void deveRecusar_quandoValorVazio() {
        recusa(form("P", List.of(opcao("Cor", " ")), variante("1", 1, " ")), "Informe o valor na opção Cor.");
    }

    @Test
    @DisplayName("RN05 nome de opção e valor com 30 caracteres são aceitos e com 31 são recusados")
    void deveValidarOLimiteDe30_quandoNomeDaOpcaoEValor() {
        String trinta = "x".repeat(30);
        assertThat(criar(form("P", List.of(opcao(trinta, trinta)), variante("1", 1, trinta))).opcoes()).hasSize(1);

        recusa(form("P", List.of(opcao("x".repeat(31), "a")), variante("1", 1, "a")),
                "O nome da opção deve ter até 30 caracteres.");
        recusa(form("P", List.of(opcao("Cor", "x".repeat(31))), variante("1", 1, "x")),
                "O valor deve ter até 30 caracteres.");
    }

    @Test
    @DisplayName("T20 variante com valor de só uma das duas opções é recusada")
    void deveRecusar_quandoVarianteSemValorDeUmaOpcao() {
        recusa(form("P", List.of(opcao("Cor", "Preta"), opcao("Tamanho", "M")), variante("1", 1, "Preta")),
                "Cada variante precisa de um valor de cada opção.");
    }

    @Test
    @DisplayName("T20 variante com valor que não existe na opção é recusada")
    void deveRecusar_quandoVarianteComValorInexistente() {
        recusa(form("P", List.of(opcao("Cor", "Preta")), variante("1", 1, "Verde")),
                "O valor Verde não existe na opção Cor.");
    }

    @Test
    @DisplayName("T20 variante com valor da opção em outra caixa acha o valor")
    void deveAcharOValor_quandoOutraCaixa() {
        ProdutoDetalhe detalhe = criar(form("P", List.of(opcao("Cor", "Preta")), variante("1", 1, "preta")));

        assertThat(detalhe.variantes()).singleElement().extracting(VarianteDetalhe::nome).isEqualTo("Preta");
    }

    @Test
    @DisplayName("T21 duas variantes com a mesma combinação são recusadas")
    void deveRecusar_quandoCombinacaoRepetida() {
        recusa(form("P", List.of(opcao("Cor", "Preta", "Branca"), opcao("Tamanho", "M")),
                variante("1", 1, "Preta", "M"), variante("2", 2, "preta", "m")),
                "Há duas variantes com a mesma combinação: Preta · M.");
    }

    @Test
    @DisplayName("T22 produto sem opção com duas variantes é recusado")
    void deveRecusar_quandoSemOpcaoComDuasVariantes() {
        recusa(form("P", List.of(), variante("1", 1), variante("2", 2)),
                "Um produto sem opções tem uma única variante.");
    }

    @Test
    @DisplayName("T22 produto sem opção e sem variante é recusado")
    void deveRecusar_quandoSemOpcaoESemVariante() {
        recusa(form("P", List.of()), "Um produto sem opções tem uma única variante.");
    }

    @Test
    @DisplayName("RN05 opção ausente na lista é recusada, e opção sem lista de valores precisa de um valor")
    void deveRecusar_quandoOpcaoNulaOuSemLista() {
        recusa(form("P", Arrays.asList((OpcaoForm) null), variante("1", 1)), "Informe o nome da opção.");
        recusa(form("P", List.of(new OpcaoForm("Cor", null)), variante("1", 1, "x")),
                "A opção Cor precisa de pelo menos um valor.");
    }

    @Test
    @DisplayName("RN06 variante ausente na lista é recusada e variante sem lista de valores precisa de um valor por opção")
    void deveRecusar_quandoVarianteNulaOuSemValores() {
        recusa(form("P", List.of(), (VarianteForm) null), "Informe os dados da variante.");
        recusa(form("P", List.of(opcao("Cor", "Preta")),
                new VarianteForm(null, new BigDecimal("1"), 1, true, null)),
                "Cada variante precisa de um valor de cada opção.");
    }

    @Test
    @DisplayName("RN06 valor nulo na variante é um valor que não existe na opção")
    void deveRecusar_quandoValorDaVarianteNulo() {
        recusa(form("P", List.of(opcao("Cor", "Preta")), variante("1", 1, (String) null)),
                "O valor  não existe na opção Cor.");
    }

    @Test
    @DisplayName("T22 listas ausentes contam como vazias")
    void deveRecusar_quandoListasAusentes() {
        recusa(new ProdutoForm("P", null, null, true, null, null), "Um produto sem opções tem uma única variante.");
    }

    @Test
    @DisplayName("T23 100 variantes são aceitas e 101 são recusadas")
    void deveAceitar100ERecusar101_quandoVariantes() {
        assertThat(criar(combinacoes(100)).variantes()).hasSize(100);
        recusa(combinacoes(101), "Um produto tem no máximo 100 variantes.");
    }

    /** Duas opções (20 x 6 valores) dão até 120 combinações; devolve as {@code quantidade} primeiras. */
    private static ProdutoForm combinacoes(int quantidade) {
        List<String> a = IntStream.rangeClosed(1, 20).mapToObj(i -> "a" + i).toList();
        List<String> b = IntStream.rangeClosed(1, 6).mapToObj(i -> "b" + i).toList();
        List<VarianteForm> todas = new ArrayList<>();
        for (String x : a) {
            for (String y : b) {
                todas.add(variante("1", 1, x, y));
            }
        }
        return new ProdutoForm("P", null, null, true, List.of(new OpcaoForm("A", a), new OpcaoForm("B", b)),
                todas.subList(0, quantidade));
    }

    @ParameterizedTest(name = "[{index}] preço {0} é aceito")
    @ValueSource(strings = { "0.01", "99999.99", "10" })
    @DisplayName("T24 preço de 0,01 a 99.999,99 com até 2 casas é aceito")
    void deveAceitar_quandoPrecoNaFaixa(String preco) {
        assertThat(criar(simplesCom(variante(preco, 1))).variantes()).singleElement()
                .extracting(VarianteDetalhe::preco).satisfies(p -> assertThat((BigDecimal) p).isEqualByComparingTo(preco));
    }

    @ParameterizedTest(name = "[{index}] preço {0} é recusado")
    @ValueSource(strings = { "0.00", "100000.00", "1.001" })
    @DisplayName("T24 preço zero, negativo, acima de 99.999,99 ou com 3 casas é recusado")
    void deveRecusar_quandoPrecoForaDaFaixa(String preco) {
        recusa(simplesCom(variante(preco, 1)), "O preço deve ficar entre R$ 0,01 e R$ 99.999,99, com até 2 casas.");
    }

    @Test
    @DisplayName("T24 preço com zeros além da segunda casa é aceito (1,500 é 1,5)")
    void deveAceitar_quandoPrecoComZerosAlemDeDuasCasas() {
        assertThat(criar(simplesCom(variante("1.500", 1))).variantes()).hasSize(1);
    }

    @Test
    @DisplayName("T24 preço ausente é recusado")
    void deveRecusar_quandoPrecoAusente() {
        recusa(simplesCom(new VarianteForm(null, null, 1, true, List.of())),
                "O preço deve ficar entre R$ 0,01 e R$ 99.999,99, com até 2 casas.");
    }

    @ParameterizedTest(name = "[{index}] estoque {0} é aceito")
    @ValueSource(ints = { 0, 99_999 })
    @DisplayName("T25 estoque 0 e 99.999 são aceitos")
    void deveAceitar_quandoEstoqueNosLimites(int estoque) {
        assertThat(criar(simplesCom(variante("1", estoque))).variantes()).singleElement()
                .extracting(VarianteDetalhe::estoque).isEqualTo(estoque);
    }

    @ParameterizedTest(name = "[{index}] estoque {0} é recusado")
    @ValueSource(ints = { -1, 100_000 })
    @DisplayName("T25 estoque -1 e 100.000 são recusados")
    void deveRecusar_quandoEstoqueForaDaFaixa(int estoque) {
        recusa(simplesCom(variante("1", estoque)), "O estoque deve ficar entre 0 e 99999.");
    }

    @Test
    @DisplayName("T25 estoque ausente é recusado")
    void deveRecusar_quandoEstoqueAusente() {
        recusa(simplesCom(new VarianteForm(null, new BigDecimal("1"), null, true, List.of())),
                "O estoque deve ficar entre 0 e 99999.");
    }

    @Test
    @DisplayName("RN06 SKU com 40 caracteres é aceito (sem espaços das pontas), com 41 é recusado e em branco vira nulo")
    void deveValidarOSku_quandoLimiteEBranco() {
        assertThat(criar(simplesCom(comSku("  " + "s".repeat(40) + " ", "1", 1))).variantes()).singleElement()
                .extracting(VarianteDetalhe::sku).isEqualTo("s".repeat(40));
        assertThat(criar(simplesCom(comSku("   ", "1", 1))).variantes()).singleElement()
                .extracting(VarianteDetalhe::sku).isNull();
        recusa(simplesCom(comSku("s".repeat(41), "1", 1)), "O SKU deve ter até 40 caracteres.");
    }

    @Test
    @DisplayName("T26 SKU já usado por outra variante da empresa é recusado com o nome dela")
    void deveRecusarComConflito_quandoSkuJaUsadoNaEmpresa() {
        Produto outro = catalogo.produto("Camisa Básica", null, null);
        ValorOpcao[] cor = catalogo.opcao(outro, "Cor", 0, "Preta");
        Variante existente = CatalogoTeste.comId(new Variante(outro, "CB-01", new BigDecimal("1"), 1, true,
                new LinkedHashSet<>(List.of(cor[0]))), UUID.randomUUID());
        outro.adicionarVariante(existente);
        when(variantes.comSkuDaEmpresa(EMPRESA)).thenReturn(List.of(existente));

        assertThatThrownBy(() -> criar(simplesCom(comSku(" cb-01 ", "1", 1))))
                .isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("O SKU cb-01 já é usado por Preta.");
        verify(produtos, never()).save(any());
    }

    @Test
    @DisplayName("T26 SKU repetido em duas variantes do mesmo formulário é recusado")
    void deveRecusarComConflito_quandoSkuRepetidoNoFormulario() {
        ProdutoForm form = form("P", List.of(opcao("Cor", "Preta", "Branca")), comSku("CB-01", "1", 1, "Preta"),
                comSku("cb-01", "1", 1, "Branca"));

        assertThatThrownBy(() -> criar(form)).isInstanceOf(ConflitoNoCadastroException.class)
                .hasMessage("O SKU cb-01 já é usado por Preta.");
        verify(produtos, never()).save(any());
    }

    @Test
    @DisplayName("T26 SKU vazio em várias variantes é aceito")
    void deveAceitar_quandoSkuVazioEmVariasVariantes() {
        ProdutoForm form = form("P", List.of(opcao("Cor", "Preta", "Branca")), variante("1", 1, "Preta"),
                comSku("", "1", 1, "Branca"));

        assertThat(criar(form).variantes()).hasSize(2);
    }
}
