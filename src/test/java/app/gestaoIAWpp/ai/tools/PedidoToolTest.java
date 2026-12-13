package app.gestaoIAWpp.ai.tools;

import static app.gestaoIAWpp.ai.ContextoTool.CHAVE_CLIENTE_ID;
import static app.gestaoIAWpp.ai.ContextoTool.CHAVE_EMPRESA_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.ai.ToolRegistry;
import app.gestaoIAWpp.pedido.FormaEntregaResumo;
import app.gestaoIAWpp.pedido.FormaPagamentoResumo;
import app.gestaoIAWpp.pedido.FormasDisponiveis;
import app.gestaoIAWpp.pedido.NovoPedido;
import app.gestaoIAWpp.pedido.PedidoIncompletoException;
import app.gestaoIAWpp.pedido.PedidoResumo;
import app.gestaoIAWpp.pedido.PedidoService;
import app.gestaoIAWpp.pedido.StatusPedido;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.execution.ToolExecutionException;

class PedidoToolTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();
    private static final UUID ENTREGA = UUID.randomUUID();
    private static final UUID PAGAMENTO = UUID.randomUUID();
    private static final String FINALIZAR = "finalizar_pedido";

    private PedidoService servico;
    private ToolRegistry registry;
    private ToolContext ctx;

    @BeforeEach
    void setUp() {
        servico = mock(PedidoService.class);
        registry = new ToolRegistry(List.of(new PedidoTool(servico)));
        ctx = new ToolContext(Map.of(CHAVE_EMPRESA_ID, EMPRESA, CHAVE_CLIENTE_ID, CLIENTE));
    }

    private ToolCallback callback(String nome) {
        return Arrays.stream(registry.callbacks())
                .filter(c -> c.getToolDefinition().name().equals(nome))
                .findFirst().orElseThrow();
    }

    private NovoPedido finalizarCom(String entrada) {
        when(servico.finalizar(any(), any(), any())).thenReturn(
                new PedidoResumo(UUID.randomUUID(), StatusPedido.AGUARDANDO_VALIDACAO, "Retirada na loja", "Pix", null));
        callback(FINALIZAR).call(entrada, ctx);
        var captor = ArgumentCaptor.forClass(NovoPedido.class);
        verify(servico).finalizar(any(), any(), captor.capture());
        return captor.getValue();
    }

    @Test
    void deveDevolverFormasComIdNomeEExigeEndereco_quandoConsultaFormas() {
        when(servico.consultarFormas(EMPRESA)).thenReturn(new FormasDisponiveis(
                List.of(new FormaEntregaResumo(ENTREGA, "Entrega em casa", true)),
                List.of(new FormaPagamentoResumo(PAGAMENTO, "Pix"))));

        String saida = callback("consultar_formas_entrega_pagamento").call("{}", ctx);

        assertThat(saida).isEqualTo("{\"entregas\":[{\"id\":\"" + ENTREGA
                + "\",\"nome\":\"Entrega em casa\",\"exigeEndereco\":true}],"
                + "\"pagamentos\":[{\"id\":\"" + PAGAMENTO + "\",\"nome\":\"Pix\"}]}");
        verify(servico).consultarFormas(EMPRESA);
    }

    @Test
    void deveMontarEnderecoNulo_quandoTodosOsCamposDoEnderecoEstaoEmBranco() {
        NovoPedido novo = finalizarCom("{\"formaEntregaId\":\"" + ENTREGA + "\",\"cep\":\"  \","
                + "\"formaPagamentoId\":\"" + PAGAMENTO + "\"}");

        assertThat(novo).isEqualTo(new NovoPedido(ENTREGA, null, PAGAMENTO));
        verify(servico).finalizar(EMPRESA, CLIENTE, novo);
    }

    @Test
    void deveMontarEndereco_quandoAlgumCampoDoEnderecoVeio() {
        NovoPedido novo = finalizarCom("{\"formaEntregaId\":\"" + ENTREGA + "\",\"cep\":\"01310-100\","
                + "\"formaPagamentoId\":\"" + PAGAMENTO + "\"}");

        assertThat(novo.endereco()).isNotNull();
        assertThat(novo.endereco().cep()).isEqualTo("01310100");
    }

    @Test
    void deveMontarEnderecoComTodosOsCampos_quandoModeloInformaEndereco() {
        NovoPedido novo = finalizarCom("{\"formaEntregaId\":\"" + ENTREGA + "\",\"cep\":\"01310100\","
                + "\"logradouro\":\"Av. Paulista\",\"numero\":\"1000\",\"complemento\":\"ap 3\","
                + "\"bairro\":\"Bela Vista\",\"cidade\":\"São Paulo\",\"uf\":\"sp\","
                + "\"formaPagamentoId\":\"" + PAGAMENTO + "\"}");

        assertThat(novo.endereco()).isNotNull();
        assertThat(novo.endereco().logradouro()).isEqualTo("Av. Paulista");
        assertThat(novo.endereco().numero()).isEqualTo("1000");
        assertThat(novo.endereco().complemento()).isEqualTo("ap 3");
        assertThat(novo.endereco().bairro()).isEqualTo("Bela Vista");
        assertThat(novo.endereco().cidade()).isEqualTo("São Paulo");
        assertThat(novo.endereco().uf()).isEqualTo("SP");
    }

    @Test
    void devePassarIdsNulos_quandoIdsDeFormaEstaoEmBranco() {
        NovoPedido novo = finalizarCom("{\"formaEntregaId\":\"\",\"formaPagamentoId\":\"  \"}");

        assertThat(novo).isEqualTo(new NovoPedido(null, null, null));
    }

    @Test
    void deveLancarArgumentoInvalidoSemChamarODominio_quandoIdDeFormaNaoEhUuid() {
        assertThatThrownBy(() -> callback(FINALIZAR).call("{\"formaEntregaId\":\"PIX\"}", ctx))
                .isInstanceOf(ToolExecutionException.class)
                .hasMessage("formaEntregaId inválido. Use um id retornado por consultar_formas_entrega_pagamento.");
        verifyNoInteractions(servico);
    }

    @Test
    void deveLancarArgumentoInvalido_quandoIdDePagamentoNaoEhUuid() {
        assertThatThrownBy(() -> callback(FINALIZAR).call("{\"formaPagamentoId\":\"PIX\"}", ctx))
                .isInstanceOf(ToolExecutionException.class)
                .hasMessage("formaPagamentoId inválido. Use um id retornado por consultar_formas_entrega_pagamento.");
        verifyNoInteractions(servico);
    }

    @Test
    void devePropagarErroDeNegocio_quandoDominioRecusa() {
        when(servico.finalizar(any(), any(), any()))
                .thenThrow(new PedidoIncompletoException(List.of("forma de entrega")));

        assertThatThrownBy(() -> callback(FINALIZAR).call("{}", ctx))
                .isInstanceOf(ToolExecutionException.class)
                .hasCauseInstanceOf(PedidoIncompletoException.class)
                .hasMessage("Para finalizar o pedido, falta: forma de entrega.");
    }

    @Test
    void deveDevolverStatusEFormas_quandoPedidoFinalizado() {
        when(servico.finalizar(any(), any(), any())).thenReturn(new PedidoResumo(UUID.randomUUID(),
                StatusPedido.AGUARDANDO_VALIDACAO, "Retirada na loja", "Pix", null));

        String saida = callback(FINALIZAR).call("{\"formaEntregaId\":\"" + ENTREGA + "\"}", ctx);

        assertThat(saida).isEqualTo("{\"status\":\"AGUARDANDO_VALIDACAO\",\"formaEntrega\":\"Retirada na loja\","
                + "\"formaPagamento\":\"Pix\",\"mensagem\":\"Pedido enviado ao atendente, que vai validá-lo e "
                + "enviar o pagamento.\"}");
    }

    @Test
    void deveFalharComMensagemClara_quandoContextoSemCliente() {
        var semCliente = new ToolContext(Map.of(CHAVE_EMPRESA_ID, EMPRESA));

        assertThatThrownBy(() -> callback(FINALIZAR).call("{}", semCliente))
                .isInstanceOf(ToolExecutionException.class)
                .hasMessageContaining("Cliente ausente");
        verifyNoInteractions(servico);
    }
}
