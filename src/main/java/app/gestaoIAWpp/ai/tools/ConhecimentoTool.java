package app.gestaoIAWpp.ai.tools;

import app.gestaoIAWpp.ai.AgentTool;
import app.gestaoIAWpp.ai.ContextoTool;
import app.gestaoIAWpp.ai.tools.dto.ConsultarBaseConhecimentoResponse;
import app.gestaoIAWpp.ai.tools.dto.TrechoResponse;
import app.gestaoIAWpp.conhecimento.ConhecimentoService;
import java.util.List;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Tool de consulta à base de conhecimento da loja; só delega ao {@link ConhecimentoService}.
 * A empresa vem do {@link ToolContext}, nunca do modelo (RN13).
 */
@Component
@Order(3)
public class ConhecimentoTool implements AgentTool {

    static final String MENSAGEM_SEM_RESULTADO = "Nenhuma informação sobre isso na base da loja.";
    private static final String DESCRICAO_CONSULTAR_BASE_CONHECIMENTO = "Consulta a base de conhecimento da loja. Use quando o cliente tiver dúvidas sobre "
            + "trocas, medidas, prazos, horários de atendimento e outras regras ou informações da loja. "
            + "Nunca use para preço ou estoque: para isso use consultar_produto ou consultar_estoque. "
            + "Retorna os trechos mais relevantes (título do documento, seção e texto); responda só com "
            + "o que eles dizem. Se não houver trechos, avise o cliente que não tem essa informação.";

    private final ConhecimentoService conhecimentoService;

    public ConhecimentoTool(ConhecimentoService conhecimentoService) {
        this.conhecimentoService = conhecimentoService;
    }

    @Tool(name = "consultar_base_conhecimento", description = DESCRICAO_CONSULTAR_BASE_CONHECIMENTO)
    public ConsultarBaseConhecimentoResponse consultarBaseConhecimento(
            @ToolParam(description = "Pergunta sobre uma regra ou informação da loja.") String pergunta,
            ToolContext ctx) {
        List<TrechoResponse> trechos = conhecimentoService.buscar(ContextoTool.empresaId(ctx), pergunta).stream()
                .map(t -> new TrechoResponse(t.titulo(), t.secao(), t.texto()))
                .toList();
        return new ConsultarBaseConhecimentoResponse(trechos, trechos.isEmpty() ? MENSAGEM_SEM_RESULTADO : null);
    }
}
