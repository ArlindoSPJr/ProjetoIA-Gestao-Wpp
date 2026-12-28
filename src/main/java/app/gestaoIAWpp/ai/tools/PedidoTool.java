package app.gestaoIAWpp.ai.tools;

import app.gestaoIAWpp.ai.AgentTool;
import app.gestaoIAWpp.ai.ContextoTool;
import app.gestaoIAWpp.ai.RegistroTurno;
import app.gestaoIAWpp.ai.tools.dto.ConsultarFormasResponse;
import app.gestaoIAWpp.ai.tools.dto.FormaEntregaResponse;
import app.gestaoIAWpp.ai.tools.dto.FormaPagamentoResponse;
import app.gestaoIAWpp.ai.tools.dto.PedidoFinalizadoResponse;
import app.gestaoIAWpp.pedido.Endereco;
import app.gestaoIAWpp.pedido.FormasDisponiveis;
import app.gestaoIAWpp.pedido.NovoPedido;
import app.gestaoIAWpp.pedido.PedidoResumo;
import app.gestaoIAWpp.pedido.PedidoService;
import java.util.stream.Stream;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Tools do pedido expostas ao modelo; só traduzem a entrada e delegam ao {@link PedidoService}. Empresa e cliente
 * vêm do {@link ToolContext}, nunca do modelo; o que faltar vira pendência no domínio (RN02, RN03).
 */
@Component
@Order(4)
public class PedidoTool implements AgentTool {

    static final String MENSAGEM_PEDIDO_FINALIZADO =
            "Pedido enviado ao atendente, que vai validá-lo e enviar o pagamento.";
    private static final String DESCRICAO_CONSULTAR_FORMAS = "Lista as formas de entrega e de pagamento ativas da loja, "
            + "com o id de cada uma e, nas entregas, se exigem endereço. Use antes de finalizar o pedido; nunca "
            + "invente formas nem ids.";
    private static final String DESCRICAO_FINALIZAR = "Finaliza o pedido do cliente com o carrinho atual e o envia ao "
            + "atendente para validação. Só chame depois que o cliente confirmar o resumo do pedido. Passe só o que "
            + "o cliente já informou: o que faltar volta como pendência e "
            + "você pergunta ao cliente. Use os ids de consultar_formas_entrega_pagamento. Nunca peça nem aceite "
            + "dados de cartão.";
    private static final String DESCRICAO_ID_FORMA = " Id retornado por consultar_formas_entrega_pagamento.";

    private final PedidoService pedidos;

    public PedidoTool(PedidoService pedidos) {
        this.pedidos = pedidos;
    }

    @Tool(name = "consultar_formas_entrega_pagamento", description = DESCRICAO_CONSULTAR_FORMAS)
    public ConsultarFormasResponse consultarFormasEntregaPagamento(ToolContext ctx) {
        FormasDisponiveis formas = pedidos.consultarFormas(ContextoTool.empresaId(ctx));
        return new ConsultarFormasResponse(
                formas.entregas().stream()
                        .map(e -> new FormaEntregaResponse(e.id(), e.nome(), e.exigeEndereco()))
                        .toList(),
                formas.pagamentos().stream()
                        .map(p -> new FormaPagamentoResponse(p.id(), p.nome()))
                        .toList());
    }

    @Tool(name = RegistroTurno.FINALIZAR_PEDIDO, description = DESCRICAO_FINALIZAR)
    public PedidoFinalizadoResponse finalizarPedido(
            @ToolParam(description = "Forma de entrega escolhida." + DESCRICAO_ID_FORMA, required = false)
            String formaEntregaId,
            @ToolParam(description = "CEP do endereço de entrega.", required = false) String cep,
            @ToolParam(description = "Rua, avenida etc. do endereço de entrega.", required = false) String logradouro,
            @ToolParam(description = "Número do endereço de entrega.", required = false) String numero,
            @ToolParam(description = "Complemento do endereço (opcional).", required = false) String complemento,
            @ToolParam(description = "Bairro do endereço de entrega.", required = false) String bairro,
            @ToolParam(description = "Cidade do endereço de entrega.", required = false) String cidade,
            @ToolParam(description = "UF do endereço de entrega, 2 letras.", required = false) String uf,
            @ToolParam(description = "Forma de pagamento escolhida." + DESCRICAO_ID_FORMA, required = false)
            String formaPagamentoId,
            ToolContext ctx) {
        var novo = new NovoPedido(
                IdForma.de(formaEntregaId, "formaEntregaId"),
                montarEndereco(cep, logradouro, numero, complemento, bairro, cidade, uf),
                IdForma.de(formaPagamentoId, "formaPagamentoId"));
        PedidoResumo resumo = pedidos.finalizar(ContextoTool.empresaId(ctx), ContextoTool.clienteId(ctx), novo);
        return new PedidoFinalizadoResponse(resumo.numero(), resumo.status().name(), resumo.formaEntrega(),
                resumo.formaPagamento(), MENSAGEM_PEDIDO_FINALIZADO);
    }

    /** Sem nenhum campo com texto não há endereço; com algum, o domínio aponta o que falta. */
    private static Endereco montarEndereco(String cep, String logradouro, String numero, String complemento,
            String bairro, String cidade, String uf) {
        boolean informado = Stream.of(cep, logradouro, numero, complemento, bairro, cidade, uf)
                .anyMatch(StringUtils::hasText);
        return informado ? new Endereco(cep, logradouro, numero, complemento, bairro, cidade, uf) : null;
    }
}
