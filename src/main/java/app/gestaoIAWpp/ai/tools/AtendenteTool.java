package app.gestaoIAWpp.ai.tools;

import app.gestaoIAWpp.ai.AgentTool;
import app.gestaoIAWpp.ai.ContextoTool;
import app.gestaoIAWpp.ai.tools.dto.ChamarAtendenteResponse;
import app.gestaoIAWpp.conversa.ConversaService;
import app.gestaoIAWpp.conversa.MotivoChamado;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Tool que o modelo usa quando o cliente pede um atendente humano; só delega ao {@link ConversaService}. Empresa e
 * cliente vêm do {@link ToolContext}, nunca do modelo (RN16b).
 */
@Component
@Order(5)
public class AtendenteTool implements AgentTool {

    static final String MENSAGEM_ATENDENTE_CHAMADO =
            "Atendente chamado. Avise o cliente que um atendente vai responder por aqui.";
    private static final String DESCRICAO_CHAMAR_ATENDENTE = "Chama um atendente humano para assumir a conversa. Use "
            + "quando o cliente pedir para falar com uma pessoa ou atendente. Depois de chamar, avise o cliente que um "
            + "atendente vai responder por aqui.";

    private final ConversaService conversas;

    public AtendenteTool(ConversaService conversas) {
        this.conversas = conversas;
    }

    @Tool(name = "chamar_atendente", description = DESCRICAO_CHAMAR_ATENDENTE)
    public ChamarAtendenteResponse chamarAtendente(ToolContext ctx) {
        conversas.chamarAtendente(
                ContextoTool.empresaId(ctx), ContextoTool.clienteId(ctx), MotivoChamado.CLIENTE_PEDIU, null);
        return new ChamarAtendenteResponse(MENSAGEM_ATENDENTE_CHAMADO);
    }
}
