package app.gestaoIAWpp.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.anthropic.models.messages.OutputConfig;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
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
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionAttributes;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.tool.annotation.Tool;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

/** Compactação da memória em notas, com o agendador parado até o teste mandar compactar. */
class CompactacaoMemoriaTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();

    private final Queue<Runnable> emSegundoPlano = new ArrayDeque<>();
    /** Os pedidos ao agente e ao extrator, na ordem em que chegam. */
    private final List<Prompt> prompts = new ArrayList<>();
    private final List<Prompt> extracoes = new ArrayList<>();
    private final Queue<ChatResponse> respostasDoAgente = new ArrayDeque<>();
    private boolean apiForaDoAr;
    /** O que o extrator falso responde; o teste troca para simular falha. */
    private Supplier<ChatResponse> extrator = () -> texto("{\"procura\":\"camisa M\"}");

    private ChatModel chatModel;
    private SessionService sessoes;
    private MemoriaAgente memoria;
    private AgenteSpringAi agente;
    private Duration adiante = Duration.ZERO;
    private Scheduler agendador = Schedulers.fromExecutor(emSegundoPlano::add);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private int turnos;

    @BeforeEach
    void preparar() {
        chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(AnthropicChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class))).thenAnswer(chamada -> {
            Prompt prompt = chamada.getArgument(0);
            if (ehExtracao(prompt)) {
                extracoes.add(prompt);
                return extrator.get();
            }
            prompts.add(prompt);
            if (apiForaDoAr) {
                throw new IllegalStateException("fora do ar");
            }
            ChatResponse resposta = respostasDoAgente.poll();
            return resposta != null ? resposta : texto("ok " + prompts.size());
        });
        sessoes = DefaultSessionService.builder()
                .sessionRepository(InMemorySessionRepository.builder().build())
                .build();
        agente = novoAgente(10, 3, 15);
        logs.start();
        raiz().addAppender(logs);
    }

    @AfterEach
    void soltarLogs() {
        raiz().detachAppender(logs);
    }

    private static Logger raiz() {
        return (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    }

    private AgenteSpringAi novoAgente(int compactar, int mantidos, int teto) {
        var props = new AgenteProperties("claude-haiku-5-5", "low", 5, new AgenteProperties.Memoria(
                Duration.ofHours(24), Duration.ofHours(1), compactar, mantidos, teto));
        Clock relogio = mock(Clock.class);
        when(relogio.instant()).thenAnswer(chamada -> Instant.now().plus(adiante));
        memoria = new MemoriaAgente(sessoes, props, relogio);
        return new AgenteSpringAi(ChatClient.builder(chatModel),
                ToolCallingManager.builder().maxTotalToolCalls(10).build(),
                new ToolRegistry(List.of(new Consulta())), props, memoria, chatModel,
                agendador);
    }

    public static class Consulta implements AgentTool {
        @Tool(name = "consultar_produto", description = "consulta um produto")
        public String consultar() {
            return "Polo azul, R$ 89,90";
        }

        @Tool(name = "finalizar_pedido", description = "finaliza o pedido")
        public String finalizar() {
            return "pedido 1";
        }
    }

    // ---------- helpers ----------

    private static boolean ehExtracao(Prompt prompt) {
        return prompt.getSystemMessage().getText().equals(ExtratorDeNotas.INSTRUCOES);
    }

    private static ChatResponse texto(String texto) {
        return resposta(new AssistantMessage(texto), "end_turn");
    }

    private static ChatResponse comTool(String id, String nome) {
        return resposta(AssistantMessage.builder().content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(id, "function", nome, "{}")))
                .build(), "tool_use");
    }

    private static ChatResponse resposta(AssistantMessage mensagem, String finish) {
        return ChatResponse.builder()
                .generations(List.of(new Generation(mensagem,
                        ChatGenerationMetadata.builder().finishReason(finish).build())))
                .metadata(ChatResponseMetadata.builder().usage(new DefaultUsage(100, 20)).build())
                .build();
    }

    /** Um turno com a mensagem "mensagem N", N a partir de 1. */
    private void conversar(String mensagem) {
        turnos++;
        agente.responder(EMPRESA, CLIENTE, mensagem);
    }

    private void conversarAte(int turno) {
        while (turnos < turno) {
            conversar("mensagem " + (turnos + 1));
        }
    }

    private void compactar() {
        while (!emSegundoPlano.isEmpty()) {
            emSegundoPlano.poll().run();
        }
    }

    private Prompt ultimoPrompt() {
        return prompts.get(prompts.size() - 1);
    }

    private static List<Message> enviadas(Prompt prompt) {
        return prompt.getInstructions().stream().filter(m -> !(m instanceof SystemMessage)).toList();
    }

    /** As mensagens do cliente enviadas ao modelo, sem as notas. */
    private static List<String> doCliente(Prompt prompt) {
        return enviadas(prompt).stream()
                .filter(UserMessage.class::isInstance)
                .map(Message::getText)
                .filter(t -> !t.startsWith(NotasNaMemoria.CABECALHO))
                .toList();
    }

    private static List<String> notas(Prompt prompt) {
        return enviadas(prompt).stream()
                .map(Message::getText)
                .filter(t -> t.startsWith(NotasNaMemoria.CABECALHO))
                .toList();
    }

    private static List<String> mensagens(int de, int ate) {
        return IntStream.rangeClosed(de, ate).mapToObj(i -> "mensagem " + i).toList();
    }

    // ---------- gatilho ----------

    @Test
    void deveManterOsTurnosLiterais_quandoAindaNaoChegaNoGatilho() {
        conversarAte(9);
        compactar();
        conversar("mensagem 10");

        assertThat(doCliente(ultimoPrompt())).isEqualTo(mensagens(1, 10));
        assertThat(extracoes).isEmpty();
    }

    @Test
    void deveResponderSemEsperarACompactacao_quandoChegaNoGatilho() {
        conversarAte(9);

        AgenteResponse decimo = agente.responder(EMPRESA, CLIENTE, "mensagem 10");

        assertThat(decimo.texto()).isEqualTo("ok 10");
        assertThat(extracoes).isEmpty();
        compactar();
        assertThat(extracoes).hasSize(1);
    }

    @Test
    void deveMostrarAsNotasESomarOsTokens_quandoAMemoriaFoiCompactada() {
        extrator = () -> texto("{\"procura\":\"camisa M\",\"endereco\":[]}");
        conversarAte(10);
        compactar();

        assertThat(agente.verMemoria(CLIENTE)).isEqualTo(new MemoriaResponse(
                new Notas("camisa M", null, null, null, null, null), 3,
                new MemoriaResponse.TokensExtracao(100, 20)));

        conversarAte(17);
        compactar();

        assertThat(agente.verMemoria(CLIENTE).tokensExtracao())
                .isEqualTo(new MemoriaResponse.TokensExtracao(200, 40));
    }

    @Test
    void deveCompactarSoNoTurnoSeguinte_quandoOTurnoDoGatilhoEhInterrompidoPorExcecao() {
        conversarAte(9);
        compactar(); // esvazia a fila: daqui em diante só roda o que os próximos turnos agendarem
        apiForaDoAr = true;
        conversar("mensagem 10");
        apiForaDoAr = false;
        compactar();
        assertThat(extracoes).isEmpty();

        conversar("mensagem 11");
        compactar();

        assertThat(pedidoAoExtrator(0)).contains("Cliente: mensagem 8").doesNotContain("Cliente: mensagem 9");
    }

    @Test
    void deveCompactar_quandoOTurnoDoGatilhoCaiNoFallbackSemExcecao() {
        conversarAte(9);
        compactar();
        IntStream.rangeClosed(1, 5).forEach(i -> respostasDoAgente.add(comTool("t" + i, "consultar_produto")));

        AgenteResponse decimo = agente.responder(EMPRESA, CLIENTE, "mensagem 10");
        compactar();

        assertThat(decimo.fallback()).isTrue();
        assertThat(extracoes).hasSize(1);
    }

    // ---------- extração que falha ----------

    @Test
    void deveManterAMemoriaETentarDeNovo_quandoAExtracaoFalhaAbaixoDoTeto() {
        extrator = () -> {
            throw new IllegalStateException("tempo esgotado");
        };
        conversarAte(10);
        compactar();

        conversar("mensagem 11");

        assertThat(doCliente(ultimoPrompt())).isEqualTo(mensagens(1, 11));
        assertThat(notas(ultimoPrompt())).isEmpty();
        compactar();
        assertThat(extracoes).hasSize(2);
    }

    @Test
    void deveManterAMemoriaSemVazarNoLog_quandoARespostaNaoEhOJsonEsperado() {
        List<String> foraDoFormato = List.of("o cliente mora na Rua das Flores", "{\"outroCampo\":\"segredo\"}",
                "{\"descartados\":\"segredo\"}", "null", "");
        for (String resposta : foraDoFormato) {
            extrator = () -> texto(resposta);
            conversar("meu CPF é segredo");
            conversarAte(Math.max(10, turnos));
            compactar();
        }
        int antes = turnos;

        conversar("voltei");

        assertThat(extracoes).hasSize(foraDoFormato.size());
        assertThat(doCliente(ultimoPrompt())).hasSize(antes + 1);
        assertThat(notas(ultimoPrompt())).isEmpty();
        assertThat(logs.list).filteredOn(e -> e.getLoggerName().equals(ExtratorDeNotas.class.getName()))
                .hasSize(foraDoFormato.size())
                .allSatisfy(e -> {
                    assertThat(e.getFormattedMessage()).doesNotContain("segredo", "Rua das Flores");
                    assertThat(e.getThrowableProxy()).isNull();
                });
    }

    @Test
    void deveCortarComAsNotasAnteriores_quandoAExtracaoFalhaNoTeto() {
        extrator = () -> texto("{\"procura\":\"tênis 40\"}");
        conversarAte(10);
        compactar(); // sobram os turnos 8, 9 e 10, e as notas
        extrator = () -> {
            throw new IllegalStateException("fora do ar");
        };
        // literais: 10 no turno 17 (1ª falha) até 15 no turno 22
        while (turnos < 21) {
            conversar("mensagem " + (turnos + 1));
            compactar();
        }
        assertThat(doCliente(ultimoPrompt())).isEqualTo(mensagens(8, 21));
        conversar("mensagem 22");
        compactar();

        conversar("mensagem 23");

        assertThat(doCliente(ultimoPrompt())).isEqualTo(mensagens(20, 23));
        assertThat(notas(ultimoPrompt())).singleElement().asString().contains("tênis 40");
    }

    // ---------- o que o extrator recebe ----------

    private String pedidoAoExtrator(int vez) {
        return extracoes.get(vez).getUserMessage().getText();
    }

    @Test
    void deveLevarAsNotasAnterioresAoExtratorETrocalas_quandoCompactaDeNovo() {
        extrator = () -> texto("{\"procura\":\"camisa azul\"}");
        conversarAte(10);
        compactar();
        extrator = () -> texto("{\"procura\":\"camisa preta\"}");
        conversarAte(17);
        compactar();

        conversar("mensagem 18");

        assertThat(pedidoAoExtrator(1)).contains("camisa azul", "Cliente: mensagem 8", "Bot: ok 8",
                "Cliente: mensagem 14").doesNotContain("mensagem 15", "mensagem 7\n");
        assertThat(notas(ultimoPrompt())).singleElement().asString()
                .contains("camisa preta").doesNotContain("camisa azul");
        assertThat(doCliente(ultimoPrompt())).isEqualTo(mensagens(15, 18));
    }

    @Test
    void deveMandarSoAsFalasAoExtrator_quandoOsTurnosQueSaemTemResultadoDeTool() {
        respostasDoAgente.add(comTool("t1", "consultar_produto"));
        respostasDoAgente.add(texto("Temos a polo azul."));
        conversar("tem polo?");
        conversarAte(10);

        compactar();

        assertThat(pedidoAoExtrator(0))
                .contains("Cliente: tem polo?\nBot: Temos a polo azul.\nCliente: mensagem 2")
                .doesNotContain("R$ 89,90", "consultar_produto");
    }

    @Test
    void deveExtrairComOModeloDoAgenteESaidaNoSchemaDasNotas() {
        conversarAte(10);

        compactar();

        AnthropicChatOptions opcoes = (AnthropicChatOptions) extracoes.get(0).getOptions();
        assertThat(opcoes.getModel()).isEqualTo("claude-haiku-5-5");
        assertThat(opcoes.getOutputConfig().effort()).hasValue(OutputConfig.Effort.LOW);
        assertThat(opcoes.getOutputSchema()).contains("procura", "descartados", "formaEntrega", "formaPagamento",
                "endereco", "perguntasSemResposta");
    }

    @Test
    void deveSomarOsTokensDasTentativasQueFalharam_quandoAsNotasSaoGravadas() {
        agente = novoAgente(10, 3, 11);
        extrator = () -> texto("fora do formato");
        conversarAte(10);
        compactar(); // falha abaixo do teto: nada é gravado
        conversar("mensagem 11");

        compactar(); // falha no teto: corta e grava

        assertThat(agente.verMemoria(CLIENTE).tokensExtracao())
                .isEqualTo(new MemoriaResponse.TokensExtracao(200, 40));
    }

    // ---------- o que entra nas notas ----------

    /** Conversa até o 10º turno, com esta 1ª mensagem, compacta e devolve as notas guardadas. */
    private Notas extrair(String primeiraMensagem, String respostaDoExtrator) {
        extrator = () -> texto(respostaDoExtrator);
        conversar(primeiraMensagem);
        conversarAte(10);
        compactar();
        return agente.verMemoria(CLIENTE).notas();
    }

    @Test
    void deveDescartarOEndereco_quandoOClienteNaoOEscreveu() {
        respostasDoAgente.add(texto("Então o CEP é 01310-010?"));

        Notas notas = extrair("meu cep é 0131010, pago no pix",
                "{\"formaPagamento\":\"Pix\",\"endereco\":[\"01310-010\",\"0131010\"]}");
        conversar("e agora?");

        assertThat(notas.endereco()).containsExactly("0131010");
        assertThat(notas.formaPagamento()).isEqualTo("Pix");
        assertThat(notas(ultimoPrompt())).singleElement().asString().contains("Pix").doesNotContain("01310-010");
    }

    @Test
    void deveAceitarOEndereco_quandoSoOsEspacosSaoDiferentes() {
        Notas notas = extrair("entrega na Rua  X,\n10", "{\"endereco\":[\"Rua X, 10\"]}");

        assertThat(notas.endereco()).containsExactly("Rua X, 10");
    }

    /** O 2º caso tem um espaço não separável (U+00A0), que também é espaço em branco. */
    @ParameterizedTest
    @ValueSource(strings = {"entrega na Rua X,10", "entrega na Rua X,\u00a010"})
    void deveAceitarOEndereco_quandoOEspacoFaltaOuNaoEhOComum(String fala) {
        Notas notas = extrair(fala, "{\"endereco\":[\"Rua X, 10\"]}");

        assertThat(notas.endereco()).containsExactly("Rua X, 10");
    }

    @Test
    void deveManterOEndereco_quandoJaEstavaNasNotasAnteriores() {
        extrair("entrega na Rua X, 10", "{\"endereco\":[\"Rua X, 10\"]}");
        conversarAte(17);

        compactar();

        assertThat(pedidoAoExtrator(1)).doesNotContain("Cliente: entrega na Rua X, 10");
        assertThat(agente.verMemoria(CLIENTE).notas().endereco()).containsExactly("Rua X, 10");
    }

    @Test
    void deveCortarEIgnorarBrancos_quandoOsCamposPassamDosLimites() {
        String com200 = "a".repeat(200);
        String itens = IntStream.rangeClosed(1, 11).mapToObj(i -> "\"item " + i + "\"")
                .collect(Collectors.joining(",", "[\" \",", "]"));

        Notas notas = extrair("oi", "{\"procura\":\"" + com200 + "\",\"formaEntrega\":\"" + com200 + "b\","
                + "\"formaPagamento\":\"   \",\"descartados\":" + itens + ",\"perguntasSemResposta\":[\"\"]}");

        assertThat(notas.procura()).isEqualTo(com200);
        assertThat(notas.formaEntrega()).isEqualTo(com200);
        assertThat(notas.formaPagamento()).isNull();
        assertThat(notas.descartados()).hasSize(10).startsWith("item 1").endsWith("item 10");
        assertThat(notas.perguntasSemResposta()).isNull();
    }

    @Test
    void naoDevePartirUmEmojiAoMeio_quandoOCorteCaiNoMeioDele() {
        String com199 = "a".repeat(199);

        Notas notas = extrair("oi", "{\"procura\":\"" + com199 + "😀\"}");

        assertThat(notas.procura()).isEqualTo(com199);
    }

    // ---------- compactação atrasada ----------

    private void semNotasNemMemoriaSemDono() {
        assertThat(agente.verMemoria(CLIENTE).notas()).isNull();
        assertThat(sessoes.findByMetadata(SessionAttributes.AGENT_NAME, "atendimento")).hasSize(1);
        assertThat(sessoes.findByMetadata(SessionAttributes.PRINCIPAL_NAME, CLIENTE.toString())).hasSize(1);
    }

    @Test
    void deveDeixarAMemoriaNovaSemNotas_quandoCompactacaoRodaDepoisDoPedidoFinalizado() {
        conversarAte(10);
        String antiga = idDaMemoria();
        respostasDoAgente.add(comTool("t1", "finalizar_pedido"));
        conversar("pode fechar");
        conversar("quero outra coisa");

        compactar();

        assertThat(sessoes.findById(antiga)).isNull();
        semNotasNemMemoriaSemDono();
        conversar("e agora?");
        assertThat(doCliente(ultimoPrompt())).containsExactly("quero outra coisa", "e agora?");
    }

    /** Compacta 10 turnos e, com o extrator ainda respondendo, roda o que apaga a memória. */
    private String compactarEnquanto(Runnable apagaAMemoria) {
        conversarAte(10);
        String antiga = idDaMemoria();
        extrator = () -> {
            apagaAMemoria.run();
            return texto("{\"procura\":\"camisa M\"}");
        };
        compactar();
        assertThat(extracoes).hasSize(1);
        assertThat(sessoes.findById(antiga)).isNull();
        return antiga;
    }

    @Test
    void naoDeveGravarNotasNaMemoriaNova_quandoOPedidoEhFinalizadoDuranteAExtracao() {
        compactarEnquanto(() -> {
            respostasDoAgente.add(comTool("t1", "finalizar_pedido"));
            conversar("pode fechar");
            conversar("quero outra coisa");
        });

        semNotasNemMemoriaSemDono();
    }

    @Test
    void naoDeveGravarNotasNaMemoriaNova_quandoAAnteriorVenceDuranteAExtracao() {
        compactarEnquanto(() -> {
            adiante = Duration.ofHours(25);
            conversar("voltei");
        });

        semNotasNemMemoriaSemDono();
    }

    @Test
    void naoDeveRecriarAMemoria_quandoOResetAconteceDuranteAExtracao() {
        compactarEnquanto(() -> agente.reiniciarConversas());

        assertThat(sessoes.findByMetadata(SessionAttributes.AGENT_NAME, "atendimento")).isEmpty();
    }

    @Test
    void naoDeveChamarOExtrator_quandoOPedidoFoiFinalizadoNoTurnoQueCompactaria() {
        // a compactação roda antes de o turno devolver a resposta: a memória ainda não foi apagada
        agendador = Schedulers.immediate();
        agente = novoAgente(10, 3, 15);
        conversarAte(9);
        respostasDoAgente.add(comTool("t1", "finalizar_pedido"));

        conversar("pode fechar");

        assertThat(extracoes).isEmpty();
    }

    // ---------- conversa longa ----------

    /** O texto que vai ao modelo no 14º turno de uma conversa em que só o 1º diz o tamanho. */
    private String textoDoDecimoQuartoTurno(int compactar, int teto) {
        agente = novoAgente(compactar, 3, teto);
        UUID cliente = UUID.randomUUID();
        for (int i = 1; i <= 14; i++) {
            respostasDoAgente.add(comTool("t" + i, "consultar_produto"));
            agente.responder(EMPRESA, cliente, i == 1 ? "eu uso M" : "mensagem " + i);
            compactar();
        }
        // o 14º turno chamou uma tool: a penúltima chamada é a que abre o turno
        return prompts.get(prompts.size() - 2).getInstructions().stream()
                .map(mensagem -> mensagem instanceof ToolResponseMessage resultado
                        ? resultado.getResponses().toString() : mensagem.getText())
                .collect(Collectors.joining("\n"));
    }

    @Test
    void deveEnviarMenosTextoSemPerderOTamanho_quandoAConversaLongaEhCompactada() {
        // o extrator só anota o tamanho se ele estiver nas falas que recebeu
        extrator = () -> texto(extracoes.get(extracoes.size() - 1).getUserMessage().getText().contains("uso M")
                ? "{\"procura\":\"camisa, uso M\"}" : "{}");

        String comCompactacao = textoDoDecimoQuartoTurno(10, 15);
        int extracoesFeitas = extracoes.size();
        String semCompactacao = textoDoDecimoQuartoTurno(100, 101);

        assertThat(extracoesFeitas).isEqualTo(1);
        assertThat(extracoes).hasSize(1);
        assertThat(comCompactacao.length()).isLessThan(semCompactacao.length());
        assertThat(comCompactacao).contains("camisa, uso M").doesNotContain("eu uso M");
    }

    private String idDaMemoria() {
        return sessoes.findByMetadata(SessionAttributes.PRINCIPAL_NAME, CLIENTE.toString()).get(0).id();
    }

}
