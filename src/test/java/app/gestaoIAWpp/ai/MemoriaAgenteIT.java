package app.gestaoIAWpp.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.session.SessionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import reactor.core.scheduler.Schedulers;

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

    @Autowired
    SessionService sessoes;

    @Autowired
    ToolCallingManager manager;

    @Autowired
    ToolRegistry tools;

    @Autowired
    AgenteProperties props;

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

    // ---------- compactação ----------

    private final Queue<Runnable> emSegundoPlano = new ArrayDeque<>();
    private int extracoes;

    /** Um agente novo sobre o mesmo banco, com a compactação parada até o teste mandar. */
    private AgenteSpringAi novoAgente() {
        return new AgenteSpringAi(ChatClient.builder(chatModel), manager, tools, props,
                new MemoriaAgente(sessoes, props, Clock.systemUTC()), chatModel,
                Schedulers.fromExecutor(emSegundoPlano::add));
    }

    private void compactar() {
        while (!emSegundoPlano.isEmpty()) {
            emSegundoPlano.poll().run();
        }
    }

    /** O extrator responde com notas; o agente chama ver_carrinho quando a mensagem pede o carrinho. */
    private void modeloComExtrator(Runnable duranteAExtracao) {
        when(chatModel.call(any(Prompt.class))).thenAnswer(chamada -> {
            Prompt prompt = chamada.getArgument(0);
            if (prompt.getSystemMessage().getText().equals(ExtratorDeNotas.INSTRUCOES)) {
                extracoes++;
                duranteAExtracao.run();
                return resposta(new AssistantMessage("{\"procura\":\"camisa M\"}"), "end_turn");
            }
            Message ultima = prompt.getInstructions().get(prompt.getInstructions().size() - 1);
            if (ultima.getText().equals("meu carrinho")) {
                return resposta(AssistantMessage.builder().content("").toolCalls(List.of(
                        new AssistantMessage.ToolCall("t1", "function", "ver_carrinho", "{}"))).build(), "tool_use");
            }
            return resposta(new AssistantMessage("olá"), "end_turn");
        });
    }

    private static ChatResponse resposta(AssistantMessage mensagem, String finish) {
        return ChatResponse.builder()
                .generations(List.of(new Generation(mensagem,
                        ChatGenerationMetadata.builder().finishReason(finish).build())))
                .metadata(ChatResponseMetadata.builder().usage(new DefaultUsage(100, 20)).build())
                .build();
    }

    private static void conversar(AgenteAtendimento agente, UUID cliente, int turnos) {
        for (int i = 1; i <= turnos; i++) {
            agente.responder(UUID.randomUUID(), cliente, "mensagem " + i);
        }
    }

    @Test
    void deveEntregarNotasETurnosAoAgenteNovo_quandoAAplicacaoReinicia() {
        modeloComExtrator(() -> {
        });
        UUID cliente = UUID.randomUUID();
        AgenteSpringAi antes = novoAgente();
        conversar(antes, cliente, 9);
        antes.responder(UUID.randomUUID(), cliente, "meu carrinho");
        compactar();

        AgenteSpringAi depois = novoAgente();
        assertThat(depois.verMemoria(cliente)).isEqualTo(new MemoriaResponse(
                new Notas("camisa M", null, null, null, null, null), 3,
                new MemoriaResponse.TokensExtracao(100, 20)));
        depois.responder(UUID.randomUUID(), cliente, "voltei");

        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, atLeastOnce()).call(captor.capture());
        List<Message> enviadas = captor.getValue().getInstructions().stream()
                .filter(m -> !(m instanceof SystemMessage)).toList();
        assertThat(enviadas.get(0).getText()).startsWith(NotasNaMemoria.CABECALHO).contains("camisa M");
        assertThat(enviadas).filteredOn(m -> m instanceof UserMessage).extracting(Message::getText)
                .endsWith("mensagem 8", "mensagem 9", "meu carrinho", "voltei");
        assertThat(enviadas).filteredOn(m -> m instanceof ToolResponseMessage).hasSize(1);
    }

    @Test
    void naoDeveGravarNaMemoriaNova_quandoAAnteriorVenceDuranteAExtracao() {
        UUID cliente = UUID.randomUUID();
        AgenteSpringAi agenteNovo = novoAgente();
        modeloComExtrator(() -> {
            jdbc.update("UPDATE ai_session_event SET \"timestamp\" = \"timestamp\" - interval '25 hours'");
            agenteNovo.responder(UUID.randomUUID(), cliente, "voltei");
        });
        conversar(agenteNovo, cliente, 10);
        String vencida = sessaoDe(cliente);

        compactar();

        assertThat(extracoes).isEqualTo(1);
        assertThat(sessaoDe(cliente)).isNotEqualTo(vencida);
        assertThat(agenteNovo.verMemoria(cliente).notas()).isNull();
        assertThat(linhas("ai_session")).isEqualTo(1);
        assertThat(linhas("ai_session_event")).isEqualTo(2);
    }

    @Test
    void naoDeveDeixarMemoriaSemDono_quandoOResetAconteceDuranteAExtracao() {
        AgenteSpringAi agenteNovo = novoAgente();
        modeloComExtrator(agenteNovo::reiniciarConversas);
        conversar(agenteNovo, UUID.randomUUID(), 10);

        compactar();

        assertThat(extracoes).isEqualTo(1);
        assertThat(linhas("ai_session")).isZero();
        assertThat(linhas("ai_session_event")).isZero();
    }
}
