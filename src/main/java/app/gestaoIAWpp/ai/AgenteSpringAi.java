package app.gestaoIAWpp.ai;

import com.anthropic.models.messages.OutputConfig;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.anthropic.AnthropicCacheOptions;
import org.springframework.ai.anthropic.AnthropicCacheStrategy;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.model.tool.ToolCallLimitExceededException;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.ai.session.compaction.CompactionStrategy;
import org.springframework.ai.session.compaction.CompactionTrigger;
import org.springframework.ai.session.compaction.TurnCountTrigger;
import org.springframework.ai.session.compaction.WindowCompactionStrategy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import reactor.core.scheduler.Scheduler;

/**
 * Agente de atendimento com o Spring AI: o loop de tool calling é do framework.
 *
 * <p>A cadeia de advisors, de fora para dentro: o {@code SessionTurnAdvisor} (uma vez por turno: responde
 * chamadas de tool que ficaram sem resultado e compacta ao fim), o {@link LimiteIteracoesAdvisor} (o loop,
 * com teto de chamadas à API e registro de cada iteração), o {@code SessionMemoryAdvisor} (histórico da
 * {@link MemoriaAgente}, gravado a cada iteração) e o {@link SimpleLoggerAdvisor} (requisição e resposta em
 * DEBUG).
 *
 * <p>O histórico só acrescenta: um turno que falha fica nele, sem chamada de tool pendente.
 */
@Service
public class AgenteSpringAi implements AgenteAtendimento {

    static final String MENSAGEM_FALLBACK =
            "Desculpe, não consegui concluir agora. Vou chamar um atendente para te ajudar.";

    /** Valor de {@code StopReason.toString()} do SDK da Anthropic para um fim de turno normal. */
    private static final String FINISH_NORMAL = "end_turn";

    /** Motivo de falha sem observação a registrar: o advisor já a registrou. */
    private static final String OBSERVACAO_JA_REGISTRADA = "";

    private static final Logger log = LoggerFactory.getLogger(AgenteSpringAi.class);
    private static final int MAX_TOKENS = 16000;

    /**
     * Prompt caching do histórico da conversa e dos resultados das tools, que senão seriam reenviados como
     * entrada cheia a cada chamada do turno. TTL e tamanho mínimo ficam nos padrões do Spring AI.
     */
    private static final AnthropicCacheOptions CACHE_CONVERSA = AnthropicCacheOptions.builder()
            .strategy(AnthropicCacheStrategy.CONVERSATION_HISTORY)
            .cacheToolResults(true)
            .build();
    private static final String CAMINHO_PROMPT = "prompts/sistema-atendimento.txt";

    private final ChatClient chatClient;

    private final MemoriaAgente memoria;

    @Autowired
    public AgenteSpringAi(ChatClient.Builder builder, ToolCallingManager manager, ToolRegistry tools,
                          AgenteProperties props, MemoriaAgente memoria, ChatModel chatModel) {
        this(builder, manager, tools, props, memoria, chatModel, BaseAdvisor.DEFAULT_SCHEDULER);
    }

    /** @param emSegundoPlano onde a compactação da memória roda, depois da resposta */
    AgenteSpringAi(ChatClient.Builder builder, ToolCallingManager manager, ToolRegistry tools,
                   AgenteProperties props, MemoriaAgente memoria, ChatModel chatModel, Scheduler emSegundoPlano) {
        this.memoria = memoria;
        List<Advisor> advisors = new ArrayList<>();
        advisors.add(new LimiteIteracoesAdvisor(manager, props.maxIteracoes()));
        advisors.addAll(SessionAdvisors.builder(memoria.sessoes())
                .compaction(gatilho(memoria, props.memoria()), compactacao(chatModel, props))
                .asyncCompaction(true)
                .scheduler(emSegundoPlano)
                .build());
        advisors.add(new SimpleLoggerAdvisor(SessionMemoryAdvisor.DEFAULT_ORDER + 100));
        this.chatClient = builder
                .defaultSystem(lerPrompt())
                .defaultOptions(AnthropicChatOptions.builder()
                        .model(props.modelo())
                        .maxTokens(MAX_TOKENS)
                        .effort(OutputConfig.Effort.of(props.effort()))
                        .cacheOptions(CACHE_CONVERSA))
                .defaultToolCallbacks(ToolCallbackMonitorado.envolver(tools.callbacks()))
                .defaultAdvisors(advisors)
                .build();
    }

    /**
     * Compacta ao fim do turno que chega ao número configurado, menos no que finalizou o pedido. O
     * {@code TurnCountTrigger} dispara com MAIS turnos que o valor: para compactar no 10º, recebe 9.
     */
    private static CompactionTrigger gatilho(MemoriaAgente memoria, AgenteProperties.Memoria limites) {
        CompactionTrigger turnos = new TurnCountTrigger(limites.turnosParaCompactar() - 1);
        return pedido -> !memoria.compraTerminou(pedido.session().id()) && turnos.shouldCompact(pedido);
    }

    /** Os turnos mais novos ficam inteiros; os outros saem, trocados pelas notas do {@link ExtratorDeNotas}. */
    private static CompactionStrategy compactacao(ChatModel chatModel, AgenteProperties props) {
        ChatOptions opcoes = AnthropicChatOptions.builder()
                .model(props.modelo())
                .maxTokens(MAX_TOKENS)
                .effort(OutputConfig.Effort.of(props.effort()))
                .outputSchema(new BeanOutputConverter<>(Notas.class).getJsonSchema())
                .build();
        return WindowCompactionStrategy.builder()
                .lastTurns(props.memoria().turnosMantidos())
                .summarizer(new ExtratorDeNotas(chatModel, opcoes, props.memoria().tetoTurnos()))
                .build();
    }

    @Override
    public void reiniciarConversas() {
        memoria.apagarTodas();
    }

    @Override
    public MemoriaResponse verMemoria(UUID clienteId) {
        return memoria.ver(clienteId);
    }

    @Override
    public AgenteResponse responder(UUID empresaId, UUID clienteId, String mensagem) {
        RegistroTurno registro = new RegistroTurno();

        ChatResponse resposta;
        try {
            resposta = memoria.noTurno(clienteId, registro::pedidoFinalizado, idDaMemoria -> chatClient.prompt()
                    .user(mensagem)
                    .toolContext(Map.of(ContextoTool.CHAVE_EMPRESA_ID, empresaId,
                            ContextoTool.CHAVE_CLIENTE_ID, clienteId, RegistroTurno.CHAVE, registro))
                    .advisors(a -> a.param(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY, idDaMemoria)
                            .param(RegistroTurno.CHAVE, registro))
                    .call()
                    .chatResponse());
        } catch (RuntimeException e) {
            registrarFalha(e, clienteId, registro);
            return fallback(registro);
        }

        Optional<String> motivo = motivoDeFalha(resposta);
        if (motivo.isPresent()) {
            if (!motivo.get().isEmpty()) {
                registro.observar(motivo.get());
            }
            return fallback(registro);
        }
        return new AgenteResponse(textoDe(resposta), registro.iteracoes(), false);
    }

    /**
     * Loga a falha com o stack trace e a observa no registro só pela classe da exceção: a mensagem dela
     * pode ter dado interno e não vai para a observação (RN07).
     */
    private static void registrarFalha(RuntimeException e, UUID clienteId, RegistroTurno registro) {
        if (e instanceof FalhaTecnicaNaToolException f) {
            log.warn("Falha técnica na tool {} no turno do cliente {}.", f.nomeTool(), clienteId, f.getCause());
            registro.observar("Falha técnica na tool " + f.nomeTool() + ": " + f.getCause().getClass().getSimpleName());
        } else {
            log.warn("Falha no turno do cliente {}.", clienteId, e);
            registro.observar("Falha técnica: " + e.getClass().getSimpleName());
        }
    }

    /**
     * Diz se o turno terminou mal. Vazio = turno ok. Presente = falha, com o texto da observação a
     * registrar; {@link #OBSERVACAO_JA_REGISTRADA} quando o advisor já a registrou. A ordem das
     * checagens é a do fim de turno: limite de iterações, limite de tools, texto vazio e finish.
     */
    private static Optional<String> motivoDeFalha(ChatResponse resposta) {
        String finish = finishDe(resposta);
        if (LimiteIteracoesAdvisor.FINISH_LIMITE.equals(finish)) {
            return Optional.of(OBSERVACAO_JA_REGISTRADA);
        }
        if (ToolCallLimitExceededException.FINISH_REASON.equals(finish)) {
            return Optional.of("Atingiu o limite de tools por turno; o turno foi interrompido.");
        }
        String texto = textoDe(resposta);
        if (texto == null || texto.isBlank()) {
            return Optional.of("O modelo terminou sem texto.");
        }
        // Só "end_turn" é fim normal. finish nulo ou vazio (a Anthropic não informou o motivo) não é
        // tratado como falha: o texto não vazio, checado acima, é a garantia.
        if (finish != null && !finish.isBlank() && !FINISH_NORMAL.equalsIgnoreCase(finish)) {
            return Optional.of("O modelo parou com finish " + finish + ".");
        }
        return Optional.empty();
    }

    private static String finishDe(ChatResponse resposta) {
        return resposta == null || resposta.getResult() == null
                ? null : resposta.getResult().getMetadata().getFinishReason();
    }

    private static String textoDe(ChatResponse resposta) {
        return resposta == null || resposta.getResult() == null
                ? null : resposta.getResult().getOutput().getText();
    }

    private static AgenteResponse fallback(RegistroTurno registro) {
        return new AgenteResponse(MENSAGEM_FALLBACK, registro.iteracoes(), true);
    }

    private static String lerPrompt() {
        try {
            return new ClassPathResource(CAMINHO_PROMPT).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível ler " + CAMINHO_PROMPT, e);
        }
    }
}
