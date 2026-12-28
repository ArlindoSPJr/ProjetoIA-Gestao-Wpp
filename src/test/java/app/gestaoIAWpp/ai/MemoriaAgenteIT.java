package app.gestaoIAWpp.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** A memória no Postgres de verdade: schema da V13, repositório JDBC e a configuração do application.yaml. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MemoriaAgenteIT {

    @Autowired
    AgenteAtendimento agente;

    @Autowired
    MemoriaAgente memoria;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    ChatModel chatModel;

    @BeforeEach
    void preparar() {
        when(chatModel.getOptions()).thenReturn(AnthropicChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class))).thenReturn(ChatResponse.builder()
                .generations(List.of(new Generation(new AssistantMessage("olá"),
                        ChatGenerationMetadata.builder().finishReason("end_turn").build())))
                .build());
        agente.reiniciarConversas();
    }

    private List<String> textosDoUltimoPrompt() {
        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, atLeastOnce()).call(captor.capture());
        return captor.getValue().getInstructions().stream()
                .filter(m -> !(m instanceof SystemMessage)).map(Message::getText).toList();
    }

    private String sessaoDe(UUID cliente) {
        return jdbc.queryForObject(
                "SELECT session_id FROM ai_session_index WHERE attr_name = 'principalName' AND attr_value = ?",
                String.class, cliente.toString());
    }

    private int linhas(String tabela) {
        return jdbc.queryForObject("SELECT count(*) FROM " + tabela, Integer.class);
    }

    @Test
    void deveManterMemoriasSeparadas_quandoClientesDeDuasEmpresas() {
        UUID empresaA = UUID.randomUUID();
        UUID empresaB = UUID.randomUUID();
        UUID clienteA = UUID.randomUUID();
        UUID clienteB = UUID.randomUUID();

        agente.responder(empresaA, clienteA, "sou da loja A");
        agente.responder(empresaB, clienteB, "sou da loja B");
        assertThat(textosDoUltimoPrompt()).containsExactly("sou da loja B");

        agente.responder(empresaA, clienteA, "voltei");
        assertThat(textosDoUltimoPrompt()).containsExactly("sou da loja A", "olá", "voltei");
        assertThat(agente.verMemoria(clienteA).turnosLiterais()).isEqualTo(2);
        assertThat(agente.verMemoria(clienteB).turnosLiterais()).isEqualTo(1);
    }

    @Test
    void deveApagarSoAMemoriaVencida_quandoALimpezaRoda() {
        UUID vencido = UUID.randomUUID();
        UUID ativo = UUID.randomUUID();
        agente.responder(UUID.randomUUID(), vencido, "oi");
        agente.responder(UUID.randomUUID(), ativo, "oi");
        String sessaoVencida = sessaoDe(vencido);
        String sessaoAtiva = sessaoDe(ativo);
        jdbc.update("UPDATE ai_session_event SET \"timestamp\" = \"timestamp\" - interval '25 hours' "
                + "WHERE session_id = ?", sessaoVencida);

        memoria.apagarVencidas();

        assertThat(jdbc.queryForList("SELECT id FROM ai_session", String.class)).containsExactly(sessaoAtiva);
        assertThat(jdbc.queryForList("SELECT DISTINCT session_id FROM ai_session_event", String.class))
                .containsExactly(sessaoAtiva);
    }

    @Test
    void deveEsvaziarAsTabelasDaSessao_quandoReinicia() {
        agente.responder(UUID.randomUUID(), UUID.randomUUID(), "oi");
        agente.responder(UUID.randomUUID(), UUID.randomUUID(), "oi");
        assertThat(linhas("ai_session")).isEqualTo(2);

        agente.reiniciarConversas();

        assertThat(linhas("ai_session")).isZero();
        assertThat(linhas("ai_session_index")).isZero();
        assertThat(linhas("ai_session_event")).isZero();
    }
}
