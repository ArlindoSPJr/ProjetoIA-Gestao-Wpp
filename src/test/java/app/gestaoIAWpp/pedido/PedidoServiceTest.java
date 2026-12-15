package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.carrinho.CarrinhoResumo;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import app.gestaoIAWpp.carrinho.ItemCarrinhoResumo;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PedidoServiceTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();
    private static final UUID CARRINHO = UUID.randomUUID();
    private static final UUID PEDIDO = UUID.randomUUID();
    private static final UUID ENTREGA_ID = UUID.randomUUID();
    private static final UUID PAGAMENTO_ID = UUID.randomUUID();
    private static final int NUMERO = 7;

    @Mock
    FormaEntregaRepository entregas;

    @Mock
    FormaPagamentoRepository pagamentos;

    @Mock
    PedidoRepository pedidos;

    @Mock
    PedidoEnderecoRepository enderecos;

    @Mock
    CarrinhoService carrinho;

    @Mock
    ApplicationEventPublisher eventos;

    PedidoService service;

    @BeforeEach
    void montarServico() {
        service = new PedidoService(entregas, pagamentos, pedidos, enderecos, carrinho, eventos);
    }

    private static Endereco enderecoSujo() {
        return new Endereco("01310-100", " Avenida Paulista ", "1000", " ", "Bela Vista", "São Paulo", " sp ");
    }

    private static Endereco enderecoNormalizado() {
        return new Endereco("01310100", "Avenida Paulista", "1000", null, "Bela Vista", "São Paulo", "SP");
    }

    private static Endereco enderecoComCepInvalido() {
        return new Endereco("123", "Avenida Paulista", "1000", null, "Bela Vista", "São Paulo", "SP");
    }

    private void carrinhoComItens() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.of(CARRINHO));
        when(carrinho.ver(EMPRESA, CLIENTE)).thenReturn(new CarrinhoResumo(
                List.of(new ItemCarrinhoResumo(UUID.randomUUID(), "Camisa Básica (Preta / M)",
                        new BigDecimal("49.90"), 1)),
                new BigDecimal("49.90")));
    }

    private void entregaEncontrada(boolean exigeEndereco) {
        when(entregas.findByIdAndEmpresaIdAndAtivoTrue(ENTREGA_ID, EMPRESA))
                .thenReturn(Optional.of(formaDeEntrega(exigeEndereco)));
    }

    private static FormaEntrega formaDeEntrega(boolean exigeEndereco) {
        FormaEntrega forma = new FormaEntrega();
        ReflectionTestUtils.setField(forma, "id", ENTREGA_ID);
        ReflectionTestUtils.setField(forma, "nome", "Entrega própria");
        ReflectionTestUtils.setField(forma, "exigeEndereco", exigeEndereco);
        return forma;
    }

    private void pagamentoEncontrado() {
        when(pagamentos.findByIdAndEmpresaIdAndAtivoTrue(PAGAMENTO_ID, EMPRESA))
                .thenReturn(Optional.of(formaDePagamento()));
    }

    private static FormaPagamento formaDePagamento() {
        FormaPagamento forma = new FormaPagamento();
        ReflectionTestUtils.setField(forma, "id", PAGAMENTO_ID);
        ReflectionTestUtils.setField(forma, "nome", "Pix");
        return forma;
    }

    private void saveAtribuiId() {
        when(pedidos.proximoNumero(EMPRESA)).thenReturn(NUMERO);
        when(pedidos.save(any(Pedido.class))).thenAnswer(inv -> {
            Pedido pedido = inv.getArgument(0);
            ReflectionTestUtils.setField(pedido, "id", PEDIDO);
            return pedido;
        });
    }

    private PedidoResumo finalizar(Endereco endereco) {
        return service.finalizar(EMPRESA, CLIENTE, new NovoPedido(ENTREGA_ID, endereco, PAGAMENTO_ID));
    }

    private PedidoIncompletoException pendenciasAoFinalizar(NovoPedido novo) {
        PedidoIncompletoException lancada = catchThrowableOfType(PedidoIncompletoException.class,
                () -> service.finalizar(EMPRESA, CLIENTE, novo));
        assertThat(lancada).isNotNull();
        return lancada;
    }

    private void nadaSalvoNemPublicado() {
        verify(pedidos, never()).save(any());
        verify(pedidos, never()).proximoNumero(any());
        verifyNoInteractions(enderecos, eventos);
    }

    @Test
    @DisplayName("T01 pedido completo com endereço grava pedido e endereço normalizado e publica PedidoFinalizado")
    void deveGravarPedidoEEnderecoNormalizadoEPublicarEvento_quandoPedidoCompletoComEndereco() {
        carrinhoComItens();
        entregaEncontrada(true);
        pagamentoEncontrado();
        saveAtribuiId();

        PedidoResumo resumo = finalizar(enderecoSujo());

        ArgumentCaptor<Pedido> pedidoSalvo = ArgumentCaptor.forClass(Pedido.class);
        verify(pedidos).save(pedidoSalvo.capture());
        assertThat(pedidoSalvo.getValue()).extracting("empresaId", "clienteId", "carrinhoId", "formaEntregaId",
                "formaPagamentoId", "status", "numero")
                .containsExactly(EMPRESA, CLIENTE, CARRINHO, ENTREGA_ID, PAGAMENTO_ID,
                        StatusPedido.AGUARDANDO_VALIDACAO, NUMERO);

        ArgumentCaptor<PedidoEndereco> enderecoSalvo = ArgumentCaptor.forClass(PedidoEndereco.class);
        verify(enderecos).save(enderecoSalvo.capture());
        Endereco esperado = enderecoNormalizado();
        assertThat(enderecoSalvo.getValue()).extracting("pedidoId", "cep", "logradouro", "numero", "complemento",
                "bairro", "cidade", "uf")
                .containsExactly(PEDIDO, esperado.cep(), esperado.logradouro(), esperado.numero(),
                        esperado.complemento(), esperado.bairro(), esperado.cidade(), esperado.uf());

        ArgumentCaptor<PedidoFinalizado> evento = ArgumentCaptor.forClass(PedidoFinalizado.class);
        verify(eventos).publishEvent(evento.capture());
        assertThat(evento.getValue()).isEqualTo(new PedidoFinalizado(PEDIDO, EMPRESA, CLIENTE));

        assertThat(resumo).isEqualTo(new PedidoResumo(PEDIDO, NUMERO,
                StatusPedido.AGUARDANDO_VALIDACAO, "Entrega própria", "Pix", enderecoNormalizado()));
    }

    @Test
    @DisplayName("T02 forma que não exige endereço, sem endereço, grava só o pedido")
    void deveGravarSoOPedido_quandoFormaNaoExigeEnderecoESemEndereco() {
        carrinhoComItens();
        entregaEncontrada(false);
        pagamentoEncontrado();
        saveAtribuiId();

        PedidoResumo resumo = finalizar(null);

        verify(pedidos).save(any(Pedido.class));
        verifyNoInteractions(enderecos);
        assertThat(resumo.endereco()).isNull();
        assertThat(resumo.formaEntrega()).isEqualTo("Entrega própria");
    }

    @Test
    @DisplayName("T03 forma que não exige endereço ignora o endereço informado, mesmo inválido")
    void deveIgnorarEndereco_quandoFormaNaoExigeEndereco() {
        carrinhoComItens();
        entregaEncontrada(false);
        pagamentoEncontrado();
        saveAtribuiId();

        PedidoResumo resumo = finalizar(enderecoComCepInvalido());

        verifyNoInteractions(enderecos);
        assertThat(resumo.endereco()).isNull();
    }

    @Test
    @DisplayName("T04 sem carrinho aberto falta 'itens no carrinho' e o carrinho não é lido")
    void devePendenciarItens_quandoNaoHaCarrinhoAberto() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.empty());
        entregaEncontrada(false);
        pagamentoEncontrado();

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(ENTREGA_ID, null, PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("itens no carrinho");
        verify(carrinho, never()).ver(any(), any());
    }

    @Test
    @DisplayName("T04 carrinho aberto sem itens falta 'itens no carrinho'")
    void devePendenciarItens_quandoCarrinhoAbertoSemItens() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.of(CARRINHO));
        when(carrinho.ver(EMPRESA, CLIENTE)).thenReturn(new CarrinhoResumo(List.of(), BigDecimal.ZERO));
        entregaEncontrada(false);
        pagamentoEncontrado();

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(ENTREGA_ID, null, PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("itens no carrinho");
    }

    @Test
    @DisplayName("T05 forma de entrega nula falta 'forma de entrega' sem consultar o repositório")
    void devePendenciarEntrega_quandoIdDaEntregaNulo() {
        carrinhoComItens();
        pagamentoEncontrado();

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(null, null, PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("forma de entrega");
        verifyNoInteractions(entregas);
    }

    @Test
    @DisplayName("T06 forma de entrega inexistente, inativa ou de outra empresa não checa o endereço")
    void devePendenciarEntrega_quandoRepositorioNaoEncontraAForma() {
        carrinhoComItens();
        pagamentoEncontrado();
        when(entregas.findByIdAndEmpresaIdAndAtivoTrue(ENTREGA_ID, EMPRESA)).thenReturn(Optional.empty());

        PedidoIncompletoException e = pendenciasAoFinalizar(
                new NovoPedido(ENTREGA_ID, enderecoComCepInvalido(), PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("forma de entrega");
    }

    @Test
    @DisplayName("T07 forma de pagamento nula falta 'forma de pagamento' sem consultar o repositório")
    void devePendenciarPagamento_quandoIdDoPagamentoNulo() {
        carrinhoComItens();
        entregaEncontrada(false);

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(ENTREGA_ID, null, null));

        assertThat(e.getPendencias()).containsExactly("forma de pagamento");
        verifyNoInteractions(pagamentos);
    }

    @Test
    @DisplayName("T08 forma de pagamento inexistente, inativa ou de outra empresa falta 'forma de pagamento'")
    void devePendenciarPagamento_quandoRepositorioNaoEncontraAForma() {
        carrinhoComItens();
        entregaEncontrada(false);
        when(pagamentos.findByIdAndEmpresaIdAndAtivoTrue(PAGAMENTO_ID, EMPRESA)).thenReturn(Optional.empty());

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(ENTREGA_ID, null, PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("forma de pagamento");
    }

    @Test
    @DisplayName("T09 forma que exige endereço sem endereço falta 'endereço de entrega'")
    void devePendenciarEndereco_quandoFormaExigeEEnderecoNulo() {
        carrinhoComItens();
        entregaEncontrada(true);
        pagamentoEncontrado();

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(ENTREGA_ID, null, PAGAMENTO_ID));

        assertThat(e.getPendencias()).containsExactly("endereço de entrega");
    }

    @Test
    @DisplayName("Problema do endereço entra na lista entre a forma de entrega e a de pagamento, na ordem da RN02")
    void devePosicionarPendenciaDoEnderecoAntesDoPagamento_quandoEnderecoInvalido() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.empty());
        entregaEncontrada(true);

        PedidoIncompletoException e = pendenciasAoFinalizar(
                new NovoPedido(ENTREGA_ID, enderecoComCepInvalido(), null));

        assertThat(e.getPendencias()).containsExactly("itens no carrinho", "CEP inválido", "forma de pagamento");
    }

    @Test
    @DisplayName("T14 tudo faltando lista as três pendências na ordem, com a mensagem completa, e não grava nada")
    void deveListarTodasAsPendencias_quandoNadaFoiInformado() {
        when(carrinho.idDoAberto(EMPRESA, CLIENTE)).thenReturn(Optional.empty());

        PedidoIncompletoException e = pendenciasAoFinalizar(new NovoPedido(null, null, null));

        assertThat(e.getPendencias()).containsExactly("itens no carrinho", "forma de entrega", "forma de pagamento");
        assertThat(e).hasMessage(
                "Para finalizar o pedido, falta: itens no carrinho, forma de entrega, forma de pagamento.");
        nadaSalvoNemPublicado();
    }

    @Test
    @DisplayName("T15 cliente com pedido aguardando validação não finaliza outro e nada é gravado")
    void deveRecusar_quandoClienteJaTemPedidoAguardandoValidacao() {
        when(pedidos.existsByEmpresaIdAndClienteIdAndStatus(EMPRESA, CLIENTE, StatusPedido.AGUARDANDO_VALIDACAO))
                .thenReturn(true);

        assertThatThrownBy(() -> finalizar(enderecoSujo()))
                .isInstanceOf(PedidoJaAguardandoValidacaoException.class);

        nadaSalvoNemPublicado();
        verifyNoInteractions(carrinho);
    }

    private static Pedido pedidoNumerado(int numero, UUID entregaId, UUID pagamentoId) {
        Pedido pedido = new Pedido(EMPRESA, CLIENTE, CARRINHO, entregaId, pagamentoId, numero);
        ReflectionTestUtils.setField(pedido, "id", UUID.randomUUID());
        return pedido;
    }

    private static FormaEntrega entregaNomeada(UUID id, String nome) {
        FormaEntrega forma = new FormaEntrega();
        ReflectionTestUtils.setField(forma, "id", id);
        ReflectionTestUtils.setField(forma, "nome", nome);
        return forma;
    }

    private static FormaPagamento pagamentoNomeado(UUID id, String nome) {
        FormaPagamento forma = new FormaPagamento();
        ReflectionTestUtils.setField(forma, "id", id);
        ReflectionTestUtils.setField(forma, "nome", nome);
        return forma;
    }

    @Test
    @DisplayName("resumos sem ids devolve vazio sem consultar nenhum repositório")
    void deveDevolverVazioSemConsultar_quandoNenhumId() {
        assertThat(service.resumos(EMPRESA, List.of())).isEmpty();

        verifyNoInteractions(pedidos, entregas, pagamentos);
    }

    @Test
    @DisplayName("resumos monta numero, status e nomes das formas, com uma consulta por tipo de forma")
    void deveMontarResumosComNomesDasFormas_quandoPedidosDaEmpresa() {
        UUID entregaB = UUID.randomUUID();
        UUID pagamentoB = UUID.randomUUID();
        Pedido primeiro = pedidoNumerado(1, ENTREGA_ID, PAGAMENTO_ID);
        Pedido segundo = pedidoNumerado(2, entregaB, pagamentoB);
        List<UUID> ids = List.of(primeiro.getId(), segundo.getId());
        when(pedidos.findByEmpresaIdAndIdInOrderByNumeroAsc(EMPRESA, ids)).thenReturn(List.of(primeiro, segundo));
        when(entregas.findByEmpresaIdAndIdIn(EMPRESA, Set.of(ENTREGA_ID, entregaB)))
                .thenReturn(List.of(entregaNomeada(ENTREGA_ID, "Entrega própria"), entregaNomeada(entregaB, "Retirada")));
        when(pagamentos.findByEmpresaIdAndIdIn(EMPRESA, Set.of(PAGAMENTO_ID, pagamentoB)))
                .thenReturn(List.of(pagamentoNomeado(PAGAMENTO_ID, "Pix"), pagamentoNomeado(pagamentoB, "Dinheiro")));

        List<PedidoResumo> resumos = service.resumos(EMPRESA, ids);

        assertThat(resumos).containsExactly(
                new PedidoResumo(primeiro.getId(), 1, StatusPedido.AGUARDANDO_VALIDACAO, "Entrega própria", "Pix", null),
                new PedidoResumo(segundo.getId(), 2, StatusPedido.AGUARDANDO_VALIDACAO, "Retirada", "Dinheiro", null));
        verify(entregas).findByEmpresaIdAndIdIn(EMPRESA, Set.of(ENTREGA_ID, entregaB));
        verify(pagamentos).findByEmpresaIdAndIdIn(EMPRESA, Set.of(PAGAMENTO_ID, pagamentoB));
    }
}
