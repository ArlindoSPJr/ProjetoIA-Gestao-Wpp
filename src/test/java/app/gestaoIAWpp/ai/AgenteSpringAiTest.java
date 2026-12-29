package app.gestaoIAWpp.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.ai.tools.CarrinhoTool;
import app.gestaoIAWpp.ai.tools.ProdutoTool;
import app.gestaoIAWpp.carrinho.CarrinhoTeste;
import app.gestaoIAWpp.comum.ErroDeNegocio;
import app.gestaoIAWpp.produto.CatalogoTeste;
import app.gestaoIAWpp.produto.ProdutoService;
import com.anthropic.models.messages.OutputConfig;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.anthropic.AnthropicCacheStrategy;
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
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionAttributes;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionTurnAdvisor;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import reactor.core.scheduler.Schedulers;

class AgenteSpringAiTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();
    private static final AgenteProperties PROPS = new AgenteProperties("claude-haiku-5-5", "low", 5,
            new AgenteProperties.Memoria(Duration.ofHours(24), Duration.ofHours(1), 10, 3, 15));

    private ChatModel chatModel;
    private ProdutoService produtos;
    private String pretaM;
    private SessionService sessoes;
    private RelogioAjustavel relogio;
    private MemoriaAgente memoria;
    private AgenteSpringAi agente;
    private final Queue<Runnable> emSegundoPlano = new ArrayDeque<>();

    @BeforeEach
    void preparar() {
        chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(AnthropicChatOptions.builder().build());
        var catalogo = CatalogoTeste.lojaDemo(EMPRESA);
        produtos = spy(catalogo.produtoService());
        pretaM = catalogo.idDaVariante("Camisa Básica (Preta / M)").toString();
        var carrinho = CarrinhoTeste.servico(produtos);
        var tools = new ToolRegistry(List.of(new ProdutoTool(produtos), new CarrinhoTool(carrinho)));
        sessoes = spy(DefaultSessionService.builder()
                .sessionRepository(InMemorySessionRepository.builder().build())
                .build());
        relogio = new RelogioAjustavel();
        memoria = new MemoriaAgente(sessoes, PROPS, relogio);
        agente = novoAgente(tools);
    }

    private AgenteSpringAi novoAgente(ToolRegistry tools) {
        return new AgenteSpringAi(ChatClient.builder(chatModel),
                ToolCallingManager.builder().maxTotalToolCalls(10).build(), tools, PROPS, memoria, chatModel,
                Schedulers.fromExecutor(emSegundoPlano::add));
    }

    /** Roda as compactações que o agente agendou. */
    private void compactar() {
        while (!emSegundoPlano.isEmpty()) {
            emSegundoPlano.poll().run();
        }
    }

    /** Segue o relógio do sistema até o teste fixar um instante. */
    private static final class RelogioAjustavel extends Clock {
        private Instant fixo;

        @Override
        public Instant instant() {
            return fixo == null ? Instant.now() : fixo;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }
    }

    // ---------- helpers ----------

    private static ChatResponse comTool(String id, String nome, String args) {
        return comTools(List.of(new AssistantMessage.ToolCall(id, "function", nome, args)));
    }

    private static ChatResponse comTools(List<AssistantMessage.ToolCall> calls) {
        AssistantMessage msg = AssistantMessage.builder().content("").toolCalls(calls).build();
        return resposta(msg, "tool_use");
    }

    private static ChatResponse texto(String t) {
        return resposta(new AssistantMessage(t), "end_turn");
    }

    private static ChatResponse resposta(AssistantMessage msg, String finish) {
        return ChatResponse.builder()
                .generations(List.of(new Generation(msg,
                        ChatGenerationMetadata.builder().finishReason(finish).build())))
                .metadata(ChatResponseMetadata.builder().usage(new DefaultUsage(10, 5)).build())
                .build();
    }

    private List<Prompt> prompts(int chamadas) {
        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(chamadas)).call(captor.capture());
        return captor.getAllValues();
    }

    private Prompt ultimoPrompt() {
        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, atLeastOnce()).call(captor.capture());
        List<Prompt> todos = captor.getAllValues();
        return todos.get(todos.size() - 1);
    }

    /** As mensagens enviadas ao modelo, sem a SystemMessage. */
    private static List<Message> enviadas(Prompt prompt) {
        return prompt.getInstructions().stream().filter(m -> !(m instanceof SystemMessage)).toList();
    }

    /** Resumo legível das mensagens, para comparar históricos. */
    private static List<String> resumo(Prompt prompt) {
        List<String> r = new ArrayList<>();
        for (Message m : enviadas(prompt)) {
            if (m instanceof UserMessage u) {
                r.add("user:" + u.getText());
            } else if (m instanceof AssistantMessage a) {
                r.add(a.hasToolCalls() ? "assistant:tool_calls" : "assistant:" + a.getText());
            } else if (m instanceof ToolResponseMessage) {
                r.add("tool_result");
            } else {
                r.add(m.getMessageType() + ":" + m.getText());
            }
        }
        return r;
    }

    /** Toda chamada de tool do prompt tem o resultado logo depois, e nenhum resultado está solto. */
    private static void semChamadaSemResultado(Prompt prompt) {
        List<String> semResposta = new ArrayList<>();
        for (Message m : enviadas(prompt)) {
            if (m instanceof ToolResponseMessage resposta) {
                resposta.getResponses().forEach(r -> assertThat(semResposta.remove(r.id())).isTrue());
                continue;
            }
            assertThat(semResposta).isEmpty();
            if (m instanceof AssistantMessage a) {
                a.getToolCalls().forEach(c -> semResposta.add(c.id()));
            }
        }
        assertThat(semResposta).isEmpty();
    }

    private static List<ToolResponseMessage.ToolResponse> resultados(Prompt prompt) {
        return enviadas(prompt).stream()
                .filter(ToolResponseMessage.class::isInstance)
                .flatMap(m -> ((ToolResponseMessage) m).getResponses().stream())
                .toList();
    }

    private static ToolResponseMessage toolResult(Prompt prompt) {
        return enviadas(prompt).stream()
                .filter(m -> m instanceof ToolResponseMessage)
                .map(ToolResponseMessage.class::cast)
                .findFirst().orElseThrow();
    }

    // ---------- testes ----------

    @Test
    void toolSeguidaDeTextoRetornaTextoEIteracoes() {
        when(chatModel.call(any(Prompt.class))).thenReturn(
                comTool("t1", "consultar_produto", "{\"termo\":\"camisa preta\"}"), texto("Temos sim!"));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "tem camisa preta?");

        assertThat(r.texto()).isEqualTo("Temos sim!");
        assertThat(r.fallback()).isFalse();
        assertThat(r.iteracoes()).hasSize(2);
        IteracaoTurnoResponse primeira = r.iteracoes().get(0);
        assertThat(primeira.finishReason()).isEqualTo("tool_use");
        assertThat(primeira.toolsPedidas())
                .containsExactly(new ToolPedidaResponse("consultar_produto", "{\"termo\":\"camisa preta\"}",
                        StatusTool.OK, null));
        assertThat(primeira.tokensEntrada()).isEqualTo(10);
        assertThat(primeira.tokensSaida()).isEqualTo(5);
        assertThat(r.iteracoes().get(1).finishReason()).isEqualTo("end_turn");
    }

    @Test
    void segundaChamadaLevaOToolResultDaBusca() {
        when(chatModel.call(any(Prompt.class))).thenReturn(
                comTool("t1", "consultar_produto", "{\"termo\":\"camisa preta\"}"), texto("Temos sim!"));

        agente.responder(EMPRESA, CLIENTE, "tem camisa preta?");

        ToolResponseMessage tr = toolResult(prompts(2).get(1));
        assertThat(tr.getResponses()).hasSize(1);
        assertThat(tr.getResponses().get(0).id()).isEqualTo("t1");
        assertThat(tr.getResponses().get(0).responseData()).contains(pretaM);
    }

    @Test
    void paraNoLimiteDeIteracoesComFallback() {
        when(chatModel.call(any(Prompt.class))).thenAnswer(
                i -> comTool("t", "adicionar_ao_carrinho", "{\"varianteId\":\"" + pretaM + "\",\"quantidade\":1}"));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "quero uma camisa");

        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(r.fallback()).isTrue();
        verify(chatModel, times(5)).call(any(Prompt.class));
        verify(produtos, times(4)).baixarEstoque(UUID.fromString(pretaM), 1);
        assertThat(r.iteracoes()).hasSize(5);
        assertThat(r.iteracoes()).last().extracting(IteracaoTurnoResponse::observacao).asString()
                .contains("Atingiu o limite de 5 chamadas à API");
        List<ToolPedidaResponse> naoExecutadas = r.iteracoes().get(4).toolsPedidas();
        assertThat(naoExecutadas).isNotEmpty();
        assertThat(naoExecutadas).allSatisfy(t -> {
            assertThat(t.status()).isEqualTo(StatusTool.NAO_EXECUTADA);
            assertThat(t.erro()).isNull();
        });
    }

    @Test
    void limiteDeToolsRetornaFallback() {
        List<AssistantMessage.ToolCall> onze = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            onze.add(new AssistantMessage.ToolCall("t" + i, "function", "ver_carrinho", "{}"));
        }
        when(chatModel.call(any(Prompt.class))).thenReturn(comTools(onze));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "meu carrinho");

        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(r.fallback()).isTrue();
        assertThat(r.iteracoes()).last().extracting(IteracaoTurnoResponse::observacao).asString()
                .contains("limite de tools");
    }

    @Test
    void limiteDeIteracoesNaoDeixaChamadaSemResultado() {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(texto("olá"))
                .thenReturn(comTool("t", "ver_carrinho", "{}"), comTool("t", "ver_carrinho", "{}"),
                        comTool("t", "ver_carrinho", "{}"), comTool("t", "ver_carrinho", "{}"),
                        comTool("t", "ver_carrinho", "{}"))
                .thenReturn(texto("tudo certo"));

        agente.responder(EMPRESA, CLIENTE, "oi");
        assertThat(agente.responder(EMPRESA, CLIENTE, "meu carrinho").texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        agente.responder(EMPRESA, CLIENTE, "e agora?");

        Prompt terceiro = prompts(7).get(6);
        semChamadaSemResultado(terceiro);
        assertThat(resumo(terceiro)).containsExactly("user:oi", "assistant:olá", "user:meu carrinho",
                "assistant:tool_calls", "tool_result", "assistant:tool_calls", "tool_result",
                "assistant:tool_calls", "tool_result", "assistant:tool_calls", "tool_result",
                "assistant:tool_calls", "tool_result", "user:e agora?");
        // a 5ª tool não rodou: a biblioteca responde a chamada no turno seguinte
        assertThat(resultados(terceiro)).last().extracting(ToolResponseMessage.ToolResponse::responseData)
                .isEqualTo(SessionTurnAdvisor.UNANSWERED_TOOL_RESULT);
    }

    @Test
    void limiteDeToolsNaoDeixaChamadaSemResultado() {
        List<AssistantMessage.ToolCall> onze = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            onze.add(new AssistantMessage.ToolCall("t" + i, "function", "ver_carrinho", "{}"));
        }
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(texto("olá"), comTools(onze), texto("tudo certo"));

        agente.responder(EMPRESA, CLIENTE, "oi");
        assertThat(agente.responder(EMPRESA, CLIENTE, "meu carrinho").texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        agente.responder(EMPRESA, CLIENTE, "e agora?");

        Prompt terceiro = prompts(3).get(2);
        semChamadaSemResultado(terceiro);
        assertThat(resultados(terceiro)).hasSize(11);
        assertThat(resumo(terceiro)).containsExactly("user:oi", "assistant:olá", "user:meu carrinho",
                "assistant:tool_calls", "tool_result", "user:e agora?");
    }

    @Test
    void erroDaToolVoltaAoModelo() {
        when(chatModel.call(any(Prompt.class))).thenReturn(
                comTool("t1", "adicionar_ao_carrinho", "{\"varianteId\":\"" + pretaM + "\",\"quantidade\":999}"),
                texto("Não temos tudo isso."));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "quero 999");

        assertThat(r.texto()).isEqualTo("Não temos tudo isso.");
        assertThat(toolResult(prompts(2).get(1)).getResponses().get(0).responseData())
                .contains("Estoque insuficiente");
    }

    @Test
    void entradaComFormatoInvalidoVoltaAoModeloComoErro() {
        when(chatModel.call(any(Prompt.class))).thenReturn(
                comTool("t1", "adicionar_ao_carrinho", "{\"varianteId\":\"" + pretaM + "\",\"quantidade\":\"dois\"}"),
                texto("Quantas unidades?"));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "quero duas");

        assertThat(r.texto()).isEqualTo("Quantas unidades?");
        verify(produtos, never()).baixarEstoque(any(), anyInt());
    }

    @Test
    @DisplayName("Erro de negócio volta ao modelo com status ERRO_NEGOCIO")
    void deveVoltarAoModeloComStatusErroNegocio_quandoEstoqueInsuficiente() {
        String mensagem = "Estoque insuficiente para Camisa Básica (Preta / M): solicitado 13, disponível 12.";
        when(chatModel.call(any(Prompt.class))).thenReturn(
                comTool("t1", "adicionar_ao_carrinho", "{\"varianteId\":\"" + pretaM + "\",\"quantidade\":13}"),
                texto("Só temos 12."));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "quero 13");

        assertThat(r.texto()).isEqualTo("Só temos 12.");
        assertThat(toolResult(prompts(2).get(1)).getResponses().get(0).responseData()).contains(mensagem);
        assertThat(r.iteracoes().get(0).toolsPedidas()).singleElement().satisfies(t -> {
            assertThat(t.status()).isEqualTo(StatusTool.ERRO_NEGOCIO);
            assertThat(t.erro()).isEqualTo(mensagem);
        });
    }

    @Test
    @DisplayName("Argumento que não converte volta ao modelo com mensagem fixa")
    void deveVoltarMensagemFixa_quandoArgumentoNaoConverte() {
        String mensagem = "Os argumentos de adicionar_ao_carrinho são inválidos. Confira o formato e tente de novo.";
        when(chatModel.call(any(Prompt.class))).thenReturn(
                comTool("t1", "adicionar_ao_carrinho", "{\"varianteId\":\"" + pretaM + "\",\"quantidade\":\"dois\"}"),
                texto("Quantas unidades?"));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "quero duas");

        assertThat(toolResult(prompts(2).get(1)).getResponses().get(0).responseData()).contains(mensagem);
        verify(produtos, never()).baixarEstoque(any(), anyInt());
        assertThat(r.iteracoes().get(0).toolsPedidas()).singleElement().satisfies(t -> {
            assertThat(t.status()).isEqualTo(StatusTool.ERRO_NEGOCIO);
            assertThat(t.erro()).isEqualTo(mensagem);
        });
    }

    @Test
    @DisplayName("Exceção sem marcador interrompe o turno como falha técnica")
    void deveInterromperTurno_quandoToolLancaExcecaoSemMarcador() {
        doThrow(new RuntimeException("segredo")).when(produtos).baixarEstoque(any(), anyInt());
        when(chatModel.call(any(Prompt.class))).thenReturn(
                comTool("t1", "adicionar_ao_carrinho", "{\"varianteId\":\"" + pretaM + "\",\"quantidade\":1}"),
                texto("tudo certo"));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "quero uma");

        verify(chatModel, times(1)).call(any(Prompt.class));
        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(r.fallback()).isTrue();
        IteracaoTurnoResponse primeira = r.iteracoes().get(0);
        assertThat(primeira.toolsPedidas()).singleElement().satisfies(t -> {
            assertThat(t.status()).isEqualTo(StatusTool.FALHA_TECNICA);
            assertThat(t.erro()).isEqualTo("RuntimeException");
        });
        assertThat(primeira.observacao()).isEqualTo("Falha técnica na tool adicionar_ao_carrinho: RuntimeException");
        assertThat(r.iteracoes().toString()).doesNotContain("segredo");

        agente.responder(EMPRESA, CLIENTE, "e agora?");
        Prompt seguinte = prompts(2).get(1);
        semChamadaSemResultado(seguinte);
        assertThat(resumo(seguinte)).containsExactly("user:quero uma", "assistant:tool_calls", "tool_result",
                "user:e agora?");
        // o texto da exceção interna não chega ao modelo, nem pelos resultados das tools
        assertThat(enviadas(seguinte)).extracting(Message::getText).noneMatch(t -> t != null && t.contains("segredo"));
        assertThat(resultados(seguinte)).extracting(ToolResponseMessage.ToolResponse::responseData)
                .noneMatch(dado -> dado.contains("segredo"));
    }

    @Test
    @DisplayName("IllegalArgumentException sem marcador também é falha técnica")
    void deveInterromperTurno_quandoToolLancaIllegalArgumentSemMarcador() {
        doThrow(new IllegalArgumentException("x")).when(produtos).baixarEstoque(any(), anyInt());
        when(chatModel.call(any(Prompt.class))).thenReturn(
                comTool("t1", "adicionar_ao_carrinho", "{\"varianteId\":\"" + pretaM + "\",\"quantidade\":1}"),
                texto("tudo certo"));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "quero uma");

        verify(chatModel, times(1)).call(any(Prompt.class));
        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        IteracaoTurnoResponse primeira = r.iteracoes().get(0);
        assertThat(primeira.toolsPedidas()).singleElement().satisfies(t -> {
            assertThat(t.status()).isEqualTo(StatusTool.FALHA_TECNICA);
            assertThat(t.erro()).isEqualTo("IllegalArgumentException");
        });
        assertThat(primeira.observacao())
                .isEqualTo("Falha técnica na tool adicionar_ao_carrinho: IllegalArgumentException");
    }

    @Test
    @DisplayName("Falha técnica na 1ª tool deixa a 2ª NAO_EXECUTADA")
    void deveMarcarSegundaComoNaoExecutada_quandoPrimeiraFalha() {
        doThrow(new RuntimeException("segredo")).when(produtos).baixarEstoque(any(), anyInt());
        when(chatModel.call(any(Prompt.class))).thenReturn(comTools(List.of(
                new AssistantMessage.ToolCall("t1", "function", "adicionar_ao_carrinho",
                        "{\"varianteId\":\"" + pretaM + "\",\"quantidade\":1}"),
                new AssistantMessage.ToolCall("t2", "function", "ver_carrinho", "{}"))));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "quero uma e mostra o carrinho");

        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(r.iteracoes().get(0).toolsPedidas())
                .extracting(ToolPedidaResponse::nome, ToolPedidaResponse::status)
                .containsExactly(
                        tuple("adicionar_ao_carrinho", StatusTool.FALHA_TECNICA),
                        tuple("ver_carrinho", StatusTool.NAO_EXECUTADA));
    }

    @Test
    @DisplayName("Falha na chamada da API observa só a classe da exceção")
    void deveObservarSoAClasse_quandoChamadaDaApiFalha() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("segredo"));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "oi");

        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(r.fallback()).isTrue();
        assertThat(r.iteracoes()).last().extracting(IteracaoTurnoResponse::observacao)
                .isEqualTo("Falha técnica: RuntimeException");
    }

    @Test
    void turnoComFalhaDaApiFicaNoHistorico() {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(texto("olá"))
                .thenThrow(new RuntimeException("falha simulada"))
                .thenReturn(texto("tudo certo"));

        agente.responder(EMPRESA, CLIENTE, "oi");
        AgenteResponse falha = agente.responder(EMPRESA, CLIENTE, "tudo bem?");
        agente.responder(EMPRESA, CLIENTE, "e agora?");

        assertThat(falha.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(resumo(prompts(3).get(2)))
                .containsExactly("user:oi", "assistant:olá", "user:tudo bem?", "user:e agora?");
    }

    @Test
    void falhaDepoisDeToolNaoDeixaChamadaSemResultado() {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(comTool("t1", "ver_carrinho", "{}"))
                .thenThrow(new RuntimeException("falha simulada"))
                .thenReturn(texto("tudo certo"));

        assertThat(agente.responder(EMPRESA, CLIENTE, "meu carrinho").texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        agente.responder(EMPRESA, CLIENTE, "e agora?");

        Prompt seguinte = prompts(3).get(2);
        semChamadaSemResultado(seguinte);
        assertThat(resumo(seguinte)).containsExactly("user:meu carrinho", "assistant:tool_calls",
                "tool_result", "user:e agora?");
    }

    @Test
    void textoEmBrancoRetornaFallbackSemRespostaVaziaNaMemoria() {
        when(chatModel.call(any(Prompt.class))).thenReturn(texto("   "), texto("olá"));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "oi");
        agente.responder(EMPRESA, CLIENTE, "oi de novo");

        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(r.fallback()).isTrue();
        assertThat(r.iteracoes()).last().extracting(IteracaoTurnoResponse::observacao).asString().contains("sem texto");
        assertThat(resumo(prompts(2).get(1))).containsExactly("user:oi", "user:oi de novo");
    }

    @Test
    @DisplayName("Dois clientes têm memórias separadas")
    void deveManterMemoriasSeparadas_quandoClientesDiferentes() {
        when(chatModel.call(any(Prompt.class))).thenReturn(texto("olá"), texto("oi, B"));

        agente.responder(EMPRESA, UUID.randomUUID(), "oi");
        agente.responder(EMPRESA, UUID.randomUUID(), "oi, sou B");

        assertThat(resumo(prompts(2).get(1))).containsExactly("user:oi, sou B");
    }

    @Test
    @DisplayName("A tool recebe empresaId e clienteId no ToolContext")
    void deveEntregarEmpresaECliente_noToolContextDaTool() {
        var capturadora = new ToolCapturadora();
        var tools = new ToolRegistry(List.of(capturadora));
        var ag = novoAgente(tools);
        when(chatModel.call(any(Prompt.class))).thenReturn(comTool("t1", "capturar", "{}"), texto("ok"));

        ag.responder(EMPRESA, CLIENTE, "oi");

        assertThat(capturadora.empresaId).isEqualTo(EMPRESA);
        assertThat(capturadora.clienteId).isEqualTo(CLIENTE);
    }

    public static class ToolCapturadora implements AgentTool {
        UUID empresaId;
        UUID clienteId;

        @Tool(name = "capturar", description = "captura o contexto")
        public String capturar(ToolContext ctx) {
            empresaId = ContextoTool.empresaId(ctx);
            clienteId = ContextoTool.clienteId(ctx);
            return "ok";
        }
    }

    @Test
    void resetDuranteTurnoNaoRessuscitaConversa() {
        when(chatModel.call(any(Prompt.class)))
                .thenAnswer(i -> {
                    agente.reiniciarConversas();
                    return texto("olá");
                })
                .thenReturn(texto("de novo"));

        assertThat(agente.responder(EMPRESA, CLIENTE, "oi").texto()).isEqualTo("olá");
        agente.responder(EMPRESA, CLIENTE, "e agora?");

        assertThat(enviadas(ultimoPrompt())).hasSize(1);
    }

    @Test
    void memoriaGuardaToolsEntreTurnos() {
        when(chatModel.call(any(Prompt.class))).thenReturn(
                comTool("t1", "consultar_produto", "{\"termo\":\"camisa preta\"}"), texto("Temos sim!"),
                texto("Custa 49,90."));

        agente.responder(EMPRESA, CLIENTE, "tem camisa preta?");
        agente.responder(EMPRESA, CLIENTE, "quanto custa?");

        Prompt turno2 = prompts(3).get(2);
        assertThat(toolResult(turno2).getResponses().get(0).id()).isEqualTo("t1");
        assertThat(resumo(turno2)).containsExactly("user:tem camisa preta?", "assistant:tool_calls",
                "tool_result", "assistant:Temos sim!", "user:quanto custa?");
    }

    @Test
    void janelaCheiaComecaEmMensagemDoCliente() {
        List<ChatResponse> respostas = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            respostas.add(comTool("t" + i, "ver_carrinho", "{}"));
            respostas.add(texto("resposta " + i));
        }
        respostas.add(texto("{\"procura\":\"camisa M\"}")); // o extrator
        respostas.add(texto("fim"));
        when(chatModel.call(any(Prompt.class))).thenReturn(respostas.get(0),
                respostas.subList(1, respostas.size()).toArray(ChatResponse[]::new));
        for (int i = 0; i < 10; i++) {
            agente.responder(EMPRESA, CLIENTE, "mensagem " + i);
        }
        compactar();

        agente.responder(EMPRESA, CLIENTE, "mensagem 10");

        // as notas no lugar dos 7 primeiros turnos, os turnos 8 a 10 inteiros e a mensagem nova
        List<String> decimoPrimeiro = resumo(ultimoPrompt());
        assertThat(decimoPrimeiro).hasSize(2 + 3 * 4 + 1);
        assertThat(decimoPrimeiro.get(0)).startsWith("user:" + NotasNaMemoria.CABECALHO).contains("camisa M");
        assertThat(decimoPrimeiro.subList(2, 6)).containsExactly("user:mensagem 7", "assistant:tool_calls",
                "tool_result", "assistant:resposta 7");
        assertThat(decimoPrimeiro).endsWith("user:mensagem 9", "assistant:tool_calls", "tool_result",
                "assistant:resposta 9", "user:mensagem 10");
        assertThat(decimoPrimeiro).noneMatch(m -> m.equals("user:mensagem 6"));
        semChamadaSemResultado(ultimoPrompt());
    }

    @Test
    void requisicaoLevaModeloEffortEAsCincoTools() {
        when(chatModel.call(any(Prompt.class))).thenReturn(texto("olá"));

        agente.responder(EMPRESA, CLIENTE, "oi");

        Prompt primeiro = prompts(1).get(0);
        assertThat(primeiro.getOptions()).isInstanceOf(AnthropicChatOptions.class);
        AnthropicChatOptions opcoes = (AnthropicChatOptions) primeiro.getOptions();
        assertThat(opcoes.getModel()).isEqualTo("claude-haiku-5-5");
        assertThat(opcoes.getMaxTokens()).isEqualTo(16000);
        assertThat(opcoes.getOutputConfig().effort()).hasValue(OutputConfig.Effort.LOW);
        assertThat(((ToolCallingChatOptions) opcoes).getToolCallbacks()).hasSize(5);
        assertThat(primeiro.getInstructions()).filteredOn(m -> m instanceof SystemMessage)
                .singleElement().extracting(Message::getText).asString().isNotBlank();
    }

    @Test
    void deveEnviarCacheDoHistoricoEDosResultadosDasTools_quandoTurnoUsaTool() {
        when(chatModel.call(any(Prompt.class))).thenReturn(comTool("t1", "ver_carrinho", "{}"), texto("olá"));

        agente.responder(EMPRESA, CLIENTE, "oi");

        assertThat(prompts(2)).extracting(p -> ((AnthropicChatOptions) p.getOptions()).getCacheOptions())
                .allSatisfy(cache -> {
                    assertThat(cache.getStrategy()).isEqualTo(AnthropicCacheStrategy.CONVERSATION_HISTORY);
                    assertThat(cache.isCacheToolResults()).isTrue();
                });
    }

    @Test
    void respostaCortadaRetornaFallbackEMantemAMensagemDoCliente() {
        when(chatModel.call(any(Prompt.class))).thenReturn(
                texto("olá"), resposta(new AssistantMessage("resposta cortada"), "max_tokens"), texto("tudo certo"));

        agente.responder(EMPRESA, CLIENTE, "oi");
        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "conta uma história");
        agente.responder(EMPRESA, CLIENTE, "e agora?");

        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(r.iteracoes()).last().extracting(IteracaoTurnoResponse::observacao).asString().contains("max_tokens");
        assertThat(resumo(prompts(3).get(2))).containsExactly("user:oi", "assistant:olá", "user:conta uma história",
                "assistant:resposta cortada", "user:e agora?");
    }

    @ParameterizedTest
    @NullAndEmptySource
    void deveEntregarOTexto_quandoFinishNuloOuVazio(String finish) {
        when(chatModel.call(any(Prompt.class))).thenReturn(resposta(new AssistantMessage("olá"), finish));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "oi");

        assertThat(r.texto()).isEqualTo("olá");
        assertThat(r.fallback()).isFalse();
    }

    @Test
    void deveRetornarFallback_quandoModeloNaoDevolveGeneration() {
        ChatResponse semGeneration = ChatResponse.builder().generations(List.of()).build();
        when(chatModel.call(any(Prompt.class))).thenReturn(semGeneration);

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "oi");

        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(r.fallback()).isTrue();
    }

    @Test
    void deveRetornarFallbackSemTexto_quandoChatModelDevolveRespostaNula() {
        when(chatModel.call(any(Prompt.class))).thenReturn(null);

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "oi");

        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(r.iteracoes()).last().extracting(IteracaoTurnoResponse::observacao)
                .isEqualTo("O modelo terminou sem texto.");
    }

    @Test
    void limiteDeToolsSomandoRodadasRetornaFallback() {
        when(chatModel.call(any(Prompt.class))).thenReturn(
                comTools(verCarrinho(0, 4)), comTools(verCarrinho(4, 4)), comTools(verCarrinho(8, 3)));

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "meu carrinho");

        assertThat(r.texto()).isEqualTo(AgenteSpringAi.MENSAGEM_FALLBACK);
        assertThat(r.iteracoes()).last().extracting(IteracaoTurnoResponse::observacao).asString()
                .contains("limite de tools");
        verify(chatModel, times(3)).call(any(Prompt.class));

        when(chatModel.call(any(Prompt.class))).thenReturn(texto("ok"));
        agente.responder(EMPRESA, CLIENTE, "e agora?");
        Prompt seguinte = ultimoPrompt();
        semChamadaSemResultado(seguinte);
        assertThat(resumo(seguinte)).containsExactly("user:meu carrinho", "assistant:tool_calls", "tool_result",
                "assistant:tool_calls", "tool_result", "assistant:tool_calls", "tool_result", "user:e agora?");
    }

    // ---------- fim da memória ----------

    public static class FinalizarFalso implements AgentTool {
        boolean recusa;

        @Tool(name = "finalizar_pedido", description = "finaliza")
        public String finalizar() {
            if (recusa) {
                throw new PedidoRecusado();
            }
            return "pedido 1";
        }
    }

    private static final class PedidoRecusado extends RuntimeException implements ErroDeNegocio {
        PedidoRecusado() {
            super("Falta o endereço.");
        }
    }

    private AgenteSpringAi agenteQueFinaliza(FinalizarFalso finalizar) {
        return novoAgente(new ToolRegistry(List.of(finalizar)));
    }

    private Session memoriaDe(UUID cliente) {
        List<Session> memorias = sessoes.findByMetadata(SessionAttributes.PRINCIPAL_NAME, cliente.toString());
        assertThat(memorias).hasSize(1);
        return memorias.get(0);
    }

    private Instant ultimaAtividade(UUID cliente) {
        return sessoes.getEvents(memoriaDe(cliente).id()).getLast().getTimestamp();
    }

    @Test
    void deveApagarAMemoria_quandoPedidoFinalizado() {
        var ag = agenteQueFinaliza(new FinalizarFalso());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(comTool("t1", "finalizar_pedido", "{}"), texto("pedido feito"), texto("olá"));

        ag.responder(EMPRESA, CLIENTE, "pode fechar");
        ag.responder(EMPRESA, CLIENTE, "oi de novo");

        assertThat(resumo(ultimoPrompt())).containsExactly("user:oi de novo");
    }

    @Test
    void deveManterAMemoria_quandoFinalizarPedidoEhRecusado() {
        var finalizar = new FinalizarFalso();
        finalizar.recusa = true;
        var ag = agenteQueFinaliza(finalizar);
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(comTool("t1", "finalizar_pedido", "{}"), texto("qual o endereço?"), texto("ok"));

        ag.responder(EMPRESA, CLIENTE, "pode fechar");
        ag.responder(EMPRESA, CLIENTE, "Rua X");

        assertThat(resumo(ultimoPrompt())).startsWith("user:pode fechar").endsWith("user:Rua X");
    }

    @Test
    void deveApagarAMemoria_quandoPedidoFinalizadoETurnoCaiNoFallback() {
        var ag = agenteQueFinaliza(new FinalizarFalso());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(comTool("t1", "finalizar_pedido", "{}"))
                .thenThrow(new RuntimeException("falha simulada"))
                .thenReturn(texto("olá"));

        assertThat(ag.responder(EMPRESA, CLIENTE, "pode fechar").fallback()).isTrue();
        ag.responder(EMPRESA, CLIENTE, "oi de novo");

        assertThat(resumo(ultimoPrompt())).containsExactly("user:oi de novo");
    }

    @Test
    void deveResponderNormalmente_quandoNaoConsegueApagarAMemoria() {
        var ag = agenteQueFinaliza(new FinalizarFalso());
        doThrow(new IllegalStateException("banco fora")).when(sessoes).delete(anyString());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(comTool("t1", "finalizar_pedido", "{}"), texto("pedido feito"));

        AgenteResponse r = ag.responder(EMPRESA, CLIENTE, "pode fechar");

        assertThat(r.texto()).isEqualTo("pedido feito");
        assertThat(r.fallback()).isFalse();
    }

    @Test
    void deveManterAMemoria_quandoParadaHa24HorasExatas() {
        when(chatModel.call(any(Prompt.class))).thenReturn(texto("olá"), texto("oi"));
        agente.responder(EMPRESA, CLIENTE, "quero uma camisa");
        relogio.fixo = ultimaAtividade(CLIENTE).plus(Duration.ofHours(24));

        agente.responder(EMPRESA, CLIENTE, "voltei");

        assertThat(resumo(ultimoPrompt()))
                .containsExactly("user:quero uma camisa", "assistant:olá", "user:voltei");
    }

    @Test
    void deveApagarAMemoriaAntesDoTurno_quandoParadaHaMaisDe24Horas() {
        when(chatModel.call(any(Prompt.class))).thenReturn(texto("olá"), texto("oi"));
        agente.responder(EMPRESA, CLIENTE, "quero uma camisa");
        String anterior = memoriaDe(CLIENTE).id();
        relogio.fixo = ultimaAtividade(CLIENTE).plus(Duration.ofHours(24)).plusSeconds(1);

        agente.responder(EMPRESA, CLIENTE, "voltei");

        assertThat(resumo(ultimoPrompt())).containsExactly("user:voltei");
        assertThat(memoriaDe(CLIENTE).id()).isNotEqualTo(anterior);
    }

    @Test
    void deveCairNoFallback_quandoNaoConsegueLerAMemoria() {
        doThrow(new IllegalStateException("banco fora")).when(sessoes).findByMetadata(anyString(), anyString());

        AgenteResponse r = agente.responder(EMPRESA, CLIENTE, "oi");

        assertThat(r.fallback()).isTrue();
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void naoDeveDeixarMemoriaSemDono_quandoUmTurnoComecaNoMeioDoReset() throws InterruptedException {
        when(chatModel.call(any(Prompt.class))).thenReturn(texto("olá"));
        agente.responder(EMPRESA, CLIENTE, "oi");
        String anterior = memoriaDe(CLIENTE).id();
        var resetListou = new CountDownLatch(1);
        var turnoAchouAMemoria = new CountDownLatch(1);
        var resetTerminou = new CountDownLatch(1);
        // o reset já listou as memórias, e o turno tenta achar a dele antes de o reset apagá-las
        doAnswer(chamada -> {
            Object memorias = chamada.callRealMethod();
            resetListou.countDown();
            turnoAchouAMemoria.await(500, TimeUnit.MILLISECONDS);
            return memorias;
        }).when(sessoes).findByMetadata(eq(SessionAttributes.AGENT_NAME), anyString());
        doAnswer(chamada -> {
            Object memorias = chamada.callRealMethod();
            turnoAchouAMemoria.countDown();
            resetTerminou.await(2, TimeUnit.SECONDS);
            return memorias;
        }).doCallRealMethod().when(sessoes).findByMetadata(eq(SessionAttributes.PRINCIPAL_NAME), anyString());
        var reset = new Thread(() -> {
            agente.reiniciarConversas();
            resetTerminou.countDown();
        });

        reset.start();
        resetListou.await();
        agente.responder(EMPRESA, CLIENTE, "oi de novo");
        reset.join();

        // recriada pela biblioteca, a sessão apagada ficaria sem dono e nada a limparia
        assertThat(sessoes.findById(anterior)).isNull();
    }

    @Test
    void deveAgendarALimpezaNoIntervaloConfigurado() {
        var props = new AgenteProperties("claude-haiku-5-5", "low", 5,
                new AgenteProperties.Memoria(Duration.ofHours(24), Duration.ofMinutes(5), 10, 3, 15));
        var agendamentos = new ScheduledTaskRegistrar();

        new MemoriaAgente(sessoes, props, relogio).configureTasks(agendamentos);

        assertThat(agendamentos.getFixedDelayTaskList()).singleElement().satisfies(tarefa -> {
            assertThat(tarefa.getIntervalDuration()).isEqualTo(Duration.ofMinutes(5));
            assertThat(tarefa.getInitialDelayDuration()).isEqualTo(Duration.ofMinutes(5));
        });
    }

    @Test
    void deveApagarAsDemaisVencidas_quandoUmaExclusaoFalha() {
        when(chatModel.call(any(Prompt.class))).thenReturn(texto("olá"));
        UUID primeiro = UUID.randomUUID();
        UUID segundo = UUID.randomUUID();
        agente.responder(EMPRESA, primeiro, "oi");
        agente.responder(EMPRESA, segundo, "oi");
        String presa = memoriaDe(primeiro).id();
        doThrow(new IllegalStateException("banco fora")).when(sessoes).delete(presa);
        relogio.fixo = Instant.now().plus(Duration.ofHours(25));

        memoria.apagarVencidas();

        assertThat(memoriaDe(primeiro).id()).isEqualTo(presa);
        assertThat(sessoes.findByMetadata(SessionAttributes.PRINCIPAL_NAME, segundo.toString())).isEmpty();
    }

    @Test
    void deveManterAMemoria_quandoLimpezaAchaAtividadeRecente() {
        when(chatModel.call(any(Prompt.class))).thenReturn(texto("olá"));
        agente.responder(EMPRESA, CLIENTE, "oi");
        String id = memoriaDe(CLIENTE).id();

        memoria.apagarVencidas();

        assertThat(memoriaDe(CLIENTE).id()).isEqualTo(id);
    }

    @Test
    void deveConferirOPrazoDeNovo_quandoUmTurnoAconteceEntreAListaEOLock() {
        when(chatModel.call(any(Prompt.class))).thenReturn(texto("olá"));
        agente.responder(EMPRESA, CLIENTE, "oi");
        String id = memoriaDe(CLIENTE).id();
        var antiga = SessionEvent.builder().sessionId(id).message(new UserMessage("velha"))
                .timestamp(Instant.now().minus(Duration.ofHours(30))).build();
        // a 1ª leitura da limpeza vê a memória vencida; a 2ª, já com o lock, vê o turno novo
        doReturn(List.of(antiga)).doCallRealMethod().when(sessoes).getEvents(eq(id), any(EventFilter.class));

        memoria.apagarVencidas();

        assertThat(memoriaDe(CLIENTE).id()).isEqualTo(id);
    }

    @Test
    void deveContarAPartirDaCriacao_quandoMemoriaNaoTemEventos() {
        sessoes.create(CreateSessionRequest.builder().id("vazia")
                .metadata(SessionAttributes.PRINCIPAL_NAME, CLIENTE.toString())
                .metadata(SessionAttributes.AGENT_NAME, "atendimento").build());
        relogio.fixo = Instant.now().plus(Duration.ofHours(25));

        memoria.apagarVencidas();

        assertThat(sessoes.findById("vazia")).isNull();
    }

    // ---------- o que o simulador mostra ----------

    @Test
    void deveContarOsTurnosLiterais_quandoClienteTemMemoria() {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(comTool("t1", "ver_carrinho", "{}"), texto("vazio"), texto("ok"));

        agente.responder(EMPRESA, CLIENTE, "meu carrinho");
        assertThat(agente.verMemoria(CLIENTE))
                .isEqualTo(new MemoriaResponse(null, 1, new MemoriaResponse.TokensExtracao(0, 0)));
        for (int i = 0; i < 5; i++) {
            agente.responder(EMPRESA, CLIENTE, "mensagem " + i);
        }

        assertThat(agente.verMemoria(CLIENTE).turnosLiterais()).isEqualTo(6);

        for (int i = 5; i < 9; i++) {
            agente.responder(EMPRESA, CLIENTE, "mensagem " + i);
        }
        when(chatModel.call(any(Prompt.class))).thenReturn(texto("{}")); // o extrator
        compactar();

        // do 10º turno em diante, as notas e os 3 últimos; a mensagem das notas não conta como turno
        assertThat(agente.verMemoria(CLIENTE).turnosLiterais()).isEqualTo(3);
    }

    @Test
    void deveDevolverMemoriaVazia_semCriarNada_quandoClienteNaoConversou() {
        assertThat(agente.verMemoria(CLIENTE)).isEqualTo(MemoriaResponse.vazia());
        assertThat(sessoes.findByMetadata(SessionAttributes.PRINCIPAL_NAME, CLIENTE.toString())).isEmpty();
    }

    private static List<AssistantMessage.ToolCall> verCarrinho(int inicio, int quantas) {
        List<AssistantMessage.ToolCall> calls = new ArrayList<>();
        for (int i = inicio; i < inicio + quantas; i++) {
            calls.add(new AssistantMessage.ToolCall("t" + i, "function", "ver_carrinho", "{}"));
        }
        return calls;
    }
}
