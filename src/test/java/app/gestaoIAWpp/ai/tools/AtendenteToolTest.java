package app.gestaoIAWpp.ai.tools;

import static app.gestaoIAWpp.ai.ContextoTool.CHAVE_CLIENTE_ID;
import static app.gestaoIAWpp.ai.ContextoTool.CHAVE_EMPRESA_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import app.gestaoIAWpp.ai.ToolRegistry;
import app.gestaoIAWpp.conversa.ConversaService;
import app.gestaoIAWpp.conversa.MotivoChamado;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.execution.ToolExecutionException;

class AtendenteToolTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();

    private ConversaService conversa;
    private ToolCallback callback;

    @BeforeEach
    void setUp() {
        conversa = mock(ConversaService.class);
        callback = new ToolRegistry(List.of(new AtendenteTool(conversa))).callbacks()[0];
    }

    @Test
    void deveChamarAtendenteComClientePediu_quandoModeloChamaATool() {
        var ctx = new ToolContext(Map.of(CHAVE_EMPRESA_ID, EMPRESA, CHAVE_CLIENTE_ID, CLIENTE));

        String saida = callback.call("{}", ctx);

        verify(conversa).chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.CLIENTE_PEDIU, null);
        assertThat(saida).isEqualTo("{\"mensagem\":\"Atendente chamado. Avise o cliente que um atendente vai "
                + "responder por aqui.\"}");
    }

    @Test
    void deveFalharComMensagemClara_quandoContextoSemCliente() {
        var semCliente = new ToolContext(Map.of(CHAVE_EMPRESA_ID, EMPRESA));

        assertThatThrownBy(() -> callback.call("{}", semCliente))
                .isInstanceOf(ToolExecutionException.class)
                .hasMessageContaining("Cliente ausente");
        verifyNoInteractions(conversa);
    }
}
