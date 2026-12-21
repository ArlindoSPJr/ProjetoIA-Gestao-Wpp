package app.gestaoIAWpp.carrinho;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.comum.ErroDeNegocio;
import app.gestaoIAWpp.produto.CatalogoTeste;
import app.gestaoIAWpp.produto.VarianteNaoEncontradaException;
import app.gestaoIAWpp.produto.ProdutoService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * Regras de decisão do carrinho com os repositórios mockados. O que depende do SQL (upsert, índice
 * parcial, rollback, estoque real) está no {@code CarrinhoServiceIT}.
 */
class CarrinhoServiceTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();

    private CatalogoTeste catalogo;
    private ProdutoService produtos;
    private CarrinhoRepository carrinhos;
    private CarrinhoService carrinho;
    private UUID pretaM;
    private UUID brancaM;

    @BeforeEach
    void setUp() {
        catalogo = CatalogoTeste.lojaDemo(EMPRESA);
        produtos = spy(catalogo.produtoService());
        carrinhos = CarrinhoTeste.repositorio();
        carrinho = new CarrinhoService(produtos, carrinhos);
        pretaM = catalogo.idDaVariante("Camisa Básica (Preta / M)");
        brancaM = catalogo.idDaVariante("Camisa Básica (Branca / M)");
    }

    @Test
    @DisplayName("T17 item com 3, remover 1: item fica com 2 e devolve 1")
    void deveDiminuirItemEDevolver_quandoRemoveMenosQueOItem() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 3);

        CarrinhoResumo r = carrinho.remover(EMPRESA, CLIENTE, pretaM, 1);

        assertThat(r.itens()).singleElement().satisfies(i -> assertThat(i.quantidade()).isEqualTo(2));
        assertThat(r.total()).isEqualTo(new BigDecimal("99.80"));
        verify(produtos).devolverEstoque(pretaM, 1);
    }

    @Test
    @DisplayName("T17 item com 3, remover 3: item sai e devolve 3")
    void deveTirarItemEDevolverTudo_quandoRemoveAQuantidadeDoItem() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 3);

        assertThat(carrinho.remover(EMPRESA, CLIENTE, pretaM, 3).itens()).isEmpty();
        verify(produtos).devolverEstoque(pretaM, 3);
    }

    @Test
    @DisplayName("T17 item com 3, remover sem quantidade: item sai e devolve 3")
    void deveTirarItemEDevolverTudo_quandoRemoveSemQuantidade() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 3);
        carrinho.adicionar(EMPRESA, CLIENTE, brancaM, 1);

        CarrinhoResumo r = carrinho.remover(EMPRESA, CLIENTE, pretaM, null);

        assertThat(r.itens()).extracting(ItemCarrinhoResumo::varianteId).containsExactly(brancaM);
        verify(produtos).devolverEstoque(pretaM, 3);
    }

    @Test
    @DisplayName("T18 adicionar com 0 é recusado antes de tocar os repositórios")
    void deveRecusarAdicionar_quandoQuantidadeZero() {
        assertThatThrownBy(() -> carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 0))
                .isInstanceOf(QuantidadeInvalidaException.class)
                .isInstanceOf(ErroDeNegocio.class)
                .hasMessage("Quantidade deve ser maior que zero.");
        verifyNoInteractions(produtos, carrinhos);
    }

    @Test
    @DisplayName("CA05 adicionar com quantidade nula é recusado antes de tocar os repositórios")
    void deveRecusarAdicionar_quandoQuantidadeNula() {
        assertThatThrownBy(() -> carrinho.adicionar(EMPRESA, CLIENTE, pretaM, null))
                .isInstanceOf(QuantidadeInvalidaException.class)
                .hasMessage("Quantidade deve ser maior que zero.");
        verifyNoInteractions(produtos, carrinhos);
    }

    @Test
    @DisplayName("T18 remover com 0 é recusado antes de tocar os repositórios")
    void deveRecusarRemover_quandoQuantidadeZero() {
        assertThatThrownBy(() -> carrinho.remover(EMPRESA, CLIENTE, pretaM, 0))
                .isInstanceOf(QuantidadeInvalidaException.class)
                .hasMessage("Quantidade deve ser maior que zero.");
        verifyNoInteractions(produtos, carrinhos);
    }

    @Test
    @DisplayName("T18 adicionar com 1 é aceito e o resumo traz o preço atual da variante")
    void deveAceitarAdicionar_quandoQuantidadeUm() {
        CarrinhoResumo r = carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 1);

        assertThat(r.itens()).containsExactly(
                new ItemCarrinhoResumo(pretaM, "Camisa Básica (Preta / M)", new BigDecimal("49.90"), 1, true));
        assertThat(r.total()).isEqualTo(new BigDecimal("49.90"));
        verify(produtos).baixarEstoque(pretaM, 1);
    }

    @Test
    @DisplayName("T58 item de variante desativada ou de produto desativado fica no carrinho, marcado e fora do total")
    void deveMarcarItemETirarDoTotal_quandoVarianteOuProdutoSaiDeVenda() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 1);
        carrinho.adicionar(EMPRESA, CLIENTE, brancaM, 2);
        carrinho.adicionar(EMPRESA, CLIENTE, catalogo.idDaVariante("Boné Ajustável"), 1);
        catalogo.desativarVariante("Camisa Básica (Preta / M)");
        catalogo.desativarProdutoDaVariante("Boné Ajustável");

        CarrinhoResumo r = carrinho.ver(EMPRESA, CLIENTE);

        assertThat(r.itens()).extracting(ItemCarrinhoResumo::nome, ItemCarrinhoResumo::disponivel).containsExactly(
                tuple("Camisa Básica (Preta / M)", false),
                tuple("Camisa Básica (Branca / M)", true),
                tuple("Boné Ajustável", false));
        assertThat(r.total()).isEqualTo(new BigDecimal("99.80"));
    }

    @Test
    @DisplayName("T59 removerIndisponiveis tira só o item fora de venda, devolve o estoque dele e devolve o nome")
    void deveTirarSoOForaDeVendaEDevolverEstoque_quandoCarrinhoTemItemIndisponivel() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 2);
        carrinho.adicionar(EMPRESA, CLIENTE, brancaM, 1);
        catalogo.desativarVariante("Camisa Básica (Preta / M)");

        List<String> removidos = carrinho.removerIndisponiveis(EMPRESA, CLIENTE);

        assertThat(removidos).containsExactly("Camisa Básica (Preta / M)");
        assertThat(carrinho.ver(EMPRESA, CLIENTE).itens()).extracting(ItemCarrinhoResumo::varianteId)
                .containsExactly(brancaM);
        verify(produtos).devolverEstoque(pretaM, 2);
        verify(produtos, never()).devolverEstoque(brancaM, 1);
    }

    @Test
    @DisplayName("removerIndisponiveis com vários itens devolve o estoque em ordem de variante, para não haver deadlock")
    void deveDevolverEmOrdemDeVariante_quandoVariosItensSaemDeVenda() {
        carrinho.adicionar(EMPRESA, CLIENTE, brancaM, 1);
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 2);
        catalogo.desativarVariante("Camisa Básica (Preta / M)");
        catalogo.desativarVariante("Camisa Básica (Branca / M)");

        assertThat(carrinho.removerIndisponiveis(EMPRESA, CLIENTE))
                .containsExactly("Camisa Básica (Branca / M)", "Camisa Básica (Preta / M)");

        assertThat(carrinho.ver(EMPRESA, CLIENTE).itens()).isEmpty();
        InOrder ordem = inOrder(produtos);
        ordem.verify(produtos).devolverEstoque(pretaM, 2);
        ordem.verify(produtos).devolverEstoque(brancaM, 1);
    }

    @Test
    @DisplayName("removerIndisponiveis sem carrinho aberto não devolve nada")
    void deveDevolverListaVazia_quandoNaoHaCarrinhoAberto() {
        assertThat(carrinho.removerIndisponiveis(EMPRESA, CLIENTE)).isEmpty();
        verifyNoInteractions(produtos);
    }

    @Test
    @DisplayName("T18 remover com 1 é aceito")
    void deveAceitarRemover_quandoQuantidadeUm() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 1);

        assertThat(carrinho.remover(EMPRESA, CLIENTE, pretaM, 1).itens()).isEmpty();
        verify(produtos).devolverEstoque(pretaM, 1);
    }

    @Test
    @DisplayName("T19 remover variante fora do carrinho: erro e nenhum estoque devolvido")
    void deveRecusarRemover_quandoVarianteNaoEstaNoCarrinho() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 1);

        assertThatThrownBy(() -> carrinho.remover(EMPRESA, CLIENTE, brancaM, 1))
                .isInstanceOf(ItemNaoEstaNoCarrinhoException.class)
                .isInstanceOf(ErroDeNegocio.class)
                .hasMessage("Este item não está no carrinho.");
        verify(produtos, never()).devolverEstoque(any(), anyInt());
    }

    @Test
    @DisplayName("Review Focus: cliente sem carrinho aberto vê lista vazia e total 0.00")
    void deveDevolverCarrinhoVazio_quandoClienteNaoTemCarrinhoAberto() {
        CarrinhoResumo r = carrinho.ver(EMPRESA, CLIENTE);

        assertThat(r.itens()).isEmpty();
        assertThat(r.total()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    @DisplayName("Review Focus: remover sem carrinho aberto é 'não está no carrinho', não NullPointerException")
    void deveRecusarRemover_quandoClienteNaoTemCarrinhoAberto() {
        assertThatThrownBy(() -> carrinho.remover(EMPRESA, CLIENTE, pretaM, null))
                .isInstanceOf(ItemNaoEstaNoCarrinhoException.class)
                .hasMessage("Este item não está no carrinho.");
        verify(produtos, never()).devolverEstoque(any(), anyInt());
    }

    @Test
    @DisplayName("T19 remover só enxerga o carrinho aberto da empresa informada")
    void deveRecusarRemover_quandoCarrinhoEDeOutraEmpresa() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 1);

        assertThatThrownBy(() -> carrinho.remover(UUID.randomUUID(), CLIENTE, pretaM, null))
                .isInstanceOf(ItemNaoEstaNoCarrinhoException.class);
        verify(produtos, never()).devolverEstoque(any(), anyInt());
    }

    @Test
    @DisplayName("T20 adicionar variante não encontrada na empresa: erro sem baixar estoque")
    void deveRecusarAdicionar_quandoVarianteNaoEncontrada() {
        UUID inexistente = UUID.randomUUID();

        assertThatThrownBy(() -> carrinho.adicionar(EMPRESA, CLIENTE, inexistente, 1))
                .isInstanceOf(VarianteNaoEncontradaException.class)
                .isInstanceOf(ErroDeNegocio.class)
                .hasMessage("Variante não encontrada.");
        verify(produtos, never()).baixarEstoque(any(), anyInt());
        verifyNoInteractions(carrinhos);
    }

    @Test
    @DisplayName("RN14 reset apaga o carrinho logo depois de criado: adicionar cria de novo e grava o item")
    void deveRecriarCarrinhoEGravarItem_quandoResetApagaCarrinhoRecemCriado() {
        when(carrinhos.travarDoCliente(CLIENTE, StatusCarrinho.ABERTO))
                .thenReturn(Optional.empty())
                .thenAnswer(inv -> {
                    // Simula o reset: apaga o carrinho entre o INSERT e a trava.
                    carrinhos.findByClienteIdAndStatus(CLIENTE, StatusCarrinho.ABERTO)
                            .ifPresent(c -> carrinhos.deleteAllByIdInBatch(List.of(c.getId())));
                    return Optional.empty();
                })
                .thenAnswer(inv -> carrinhos.findByClienteIdAndStatus(CLIENTE, StatusCarrinho.ABERTO));

        CarrinhoResumo r = carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 2);

        assertThat(r.itens()).singleElement().satisfies(i -> assertThat(i.quantidade()).isEqualTo(2));
        assertThat(carrinho.ver(EMPRESA, CLIENTE)).isEqualTo(r);
    }

    @Test
    @DisplayName("M10 RN09 item cuja variante não volta do resumo: IllegalStateException com o id")
    void deveLancarIllegalState_quandoVarianteDoItemNaoVoltaDoResumo() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 1);
        doReturn(Map.of()).when(produtos).resumirVariantes(any());

        assertThatThrownBy(() -> carrinho.ver(EMPRESA, CLIENTE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Variante " + pretaM + " do carrinho não existe.");
    }

    private Carrinho carrinhoCom(UUID empresa, StatusCarrinho status, UUID variante, int quantidade) {
        Carrinho c = new Carrinho(UUID.randomUUID(), empresa, UUID.randomUUID(), status);
        c.incluir(new ItemCarrinho(UUID.randomUUID(), c, variante, quantidade));
        return c;
    }

    @Test
    @DisplayName("T21 converte o carrinho ABERTO: some do ver e o próximo item cria um carrinho novo")
    void deveConverterECriarCarrinhoNovoNoProximoItem_quandoCarrinhoAberto() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 2);
        UUID aberto = carrinho.idDoAberto(EMPRESA, CLIENTE).orElseThrow();

        carrinho.converter(EMPRESA, aberto);

        assertThat(carrinho.ver(EMPRESA, CLIENTE).itens()).isEmpty();
        carrinho.adicionar(EMPRESA, CLIENTE, brancaM, 1);
        assertThat(carrinho.idDoAberto(EMPRESA, CLIENTE)).isPresent().get().isNotEqualTo(aberto);
        assertThat(carrinho.ver(EMPRESA, CLIENTE).itens()).singleElement()
                .satisfies(i -> assertThat(i.varianteId()).isEqualTo(brancaM));
    }

    @Test
    @DisplayName("T21 converter carrinho que não está ABERTO é falha técnica")
    void deveLancarIllegalState_quandoConverterCarrinhoNaoAberto() {
        carrinho.adicionar(EMPRESA, CLIENTE, pretaM, 1);
        UUID aberto = carrinho.idDoAberto(EMPRESA, CLIENTE).orElseThrow();
        carrinho.converter(EMPRESA, aberto);

        assertThatThrownBy(() -> carrinho.converter(EMPRESA, aberto)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("T22 abandonar o carrinho CONVERTIDO devolve o estoque de cada item e o deixa ABANDONADO")
    void deveDevolverEstoqueDeCadaItemEAbandonar_quandoCarrinhoConvertido() {
        Carrinho convertido = carrinhoCom(EMPRESA, StatusCarrinho.CONVERTIDO, pretaM, 2);
        convertido.incluir(new ItemCarrinho(UUID.randomUUID(), convertido, brancaM, 3));
        carrinhos = CarrinhoTeste.repositorioCom(List.of(convertido));
        carrinho = new CarrinhoService(produtos, carrinhos);

        carrinho.abandonar(EMPRESA, convertido.getId());

        verify(produtos).devolverEstoque(pretaM, 2);
        verify(produtos).devolverEstoque(brancaM, 3);
        assertThat(convertido.getStatus()).isEqualTo(StatusCarrinho.ABANDONADO);
    }

    @Test
    @DisplayName("T22 abandonar devolve o estoque em ordem de variante, qualquer que seja a ordem dos itens (sem deadlock)")
    void deveDevolverEstoqueEmOrdemDeVariante_quandoAbandonar() {
        UUID menor = new UUID(0, 1);
        UUID maior = new UUID(0, 2);
        Carrinho convertido = carrinhoCom(EMPRESA, StatusCarrinho.CONVERTIDO, maior, 2);
        convertido.incluir(new ItemCarrinho(UUID.randomUUID(), convertido, menor, 3));
        carrinhos = CarrinhoTeste.repositorioCom(List.of(convertido));
        carrinho = new CarrinhoService(produtos, carrinhos);

        carrinho.abandonar(EMPRESA, convertido.getId());

        var ordem = org.mockito.Mockito.inOrder(produtos);
        ordem.verify(produtos).devolverEstoque(menor, 3);
        ordem.verify(produtos).devolverEstoque(maior, 2);
    }

    @Test
    @DisplayName("T23 abandonar carrinho que não está CONVERTIDO é falha técnica e não devolve estoque")
    void deveLancarIllegalStateSemDevolverEstoque_quandoAbandonarCarrinhoNaoConvertido() {
        Carrinho aberto = carrinhoCom(EMPRESA, StatusCarrinho.ABERTO, pretaM, 2);
        carrinhos = CarrinhoTeste.repositorioCom(List.of(aberto));
        carrinho = new CarrinhoService(produtos, carrinhos);

        assertThatThrownBy(() -> carrinho.abandonar(EMPRESA, aberto.getId()))
                .isInstanceOf(IllegalStateException.class);

        verify(produtos, never()).devolverEstoque(any(), anyInt());
    }

    @Test
    @DisplayName("T24 reset devolve o estoque do ABERTO e do CONVERTIDO, não do ABANDONADO, e apaga todos da empresa")
    void deveDevolverEstoqueDeAbertoEConvertidoEApagarTodos_quandoReiniciaDemo() {
        Carrinho aberto = carrinhoCom(EMPRESA, StatusCarrinho.ABERTO, pretaM, 2);
        Carrinho convertido = carrinhoCom(EMPRESA, StatusCarrinho.CONVERTIDO, brancaM, 3);
        Carrinho abandonado = carrinhoCom(EMPRESA, StatusCarrinho.ABANDONADO, pretaM, 7);
        Carrinho deOutraEmpresa = carrinhoCom(UUID.randomUUID(), StatusCarrinho.ABERTO, pretaM, 9);
        carrinhos = CarrinhoTeste.repositorioCom(List.of(aberto, convertido, abandonado, deOutraEmpresa));
        carrinho = new CarrinhoService(produtos, carrinhos);

        carrinho.reiniciarDemo(EMPRESA);

        verify(produtos).devolverEstoque(pretaM, 2);
        verify(produtos).devolverEstoque(brancaM, 3);
        verify(produtos, never()).devolverEstoque(pretaM, 7);
        verify(produtos, never()).devolverEstoque(pretaM, 9);
        assertThat(carrinhos.findByEmpresaIdAndIdIn(EMPRESA,
                List.of(aberto.getId(), convertido.getId(), abandonado.getId()))).isEmpty();
        assertThat(carrinhos.findByEmpresaIdAndIdIn(deOutraEmpresa.getEmpresaId(), List.of(deOutraEmpresa.getId())))
                .hasSize(1);
    }

    @Test
    @DisplayName("resumos devolve o resumo de cada carrinho da empresa, lendo as variantes de uma vez")
    void deveResumirCadaCarrinhoDaEmpresaEmLote_quandoPedeVariosIds() {
        Carrinho primeiro = carrinhoCom(EMPRESA, StatusCarrinho.CONVERTIDO, pretaM, 2);
        primeiro.incluir(new ItemCarrinho(UUID.randomUUID(), primeiro, brancaM, 1));
        Carrinho segundo = carrinhoCom(EMPRESA, StatusCarrinho.ABANDONADO, brancaM, 3);
        Carrinho deOutraEmpresa = carrinhoCom(UUID.randomUUID(), StatusCarrinho.CONVERTIDO, pretaM, 1);
        carrinho = new CarrinhoService(produtos,
                CarrinhoTeste.repositorioCom(List.of(primeiro, segundo, deOutraEmpresa)));

        Map<UUID, CarrinhoResumo> resumos = carrinho.resumos(EMPRESA,
                List.of(primeiro.getId(), segundo.getId(), deOutraEmpresa.getId()));

        assertThat(resumos).containsOnlyKeys(primeiro.getId(), segundo.getId());
        assertThat(resumos.get(primeiro.getId()).total()).isEqualTo(new BigDecimal("149.70"));
        assertThat(resumos.get(primeiro.getId()).itens()).extracting(ItemCarrinhoResumo::nome)
                .containsExactly("Camisa Básica (Preta / M)", "Camisa Básica (Branca / M)");
        assertThat(resumos.get(segundo.getId()).total()).isEqualTo(new BigDecimal("149.70"));
        verify(produtos).resumirVariantes(any());
    }
}
