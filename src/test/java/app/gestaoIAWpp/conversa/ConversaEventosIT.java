package app.gestaoIAWpp.conversa;

import static org.assertj.core.api.Assertions.assertThat;

import app.gestaoIAWpp.TestcontainersConfiguration;
import app.gestaoIAWpp.empresa.NumeroWhatsappService;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Ponta a ponta dos eventos do painel (T39, CA11): aplicação inteira, Tomcat de verdade e PostgreSQL via
 * Testcontainers. Os testes commitam de verdade (o AFTER_COMMIT só dispara assim), então o {@link #limpar} apaga tudo o
 * que eles criaram.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ConversaEventosIT {

    private static final int TIMEOUT_SEGUNDOS = 10;

    @LocalServerPort
    int porta;

    @Autowired
    ConversaService conversas;

    @Autowired
    NumeroWhatsappService numeros;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transacao;

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final List<Stream<String>> streamsAbertos = new ArrayList<>();
    private final List<UUID> clientesCriados = new ArrayList<>();

    /** O que o teste gravou de verdade: desfaz em ordem segura para as chaves estrangeiras, mesmo se a asserção falhar. */
    @AfterEach
    void limpar() {
        streamsAbertos.forEach(Stream::close);
        http.shutdownNow();
        for (UUID cliente : clientesCriados) {
            jdbc.update("DELETE FROM conversa WHERE cliente_id = ?", cliente);
            jdbc.update("DELETE FROM cliente WHERE id = ?", cliente);
        }
    }

    private UUID lojaDemo() {
        return numeros.empresaDoNumero("simulador-loja-demo");
    }

    private UUID cliente(UUID empresa) {
        UUID id = jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
        clientesCriados.add(id);
        return id;
    }

    private String url(String caminho) {
        return "http://localhost:" + porta + "/api/conversas" + caminho;
    }

    /**
     * Assina o stream SSE. O Spring envia os cabeçalhos ao registrar o emitter, então a resposta chegar prova que a
     * inscrição já existe: o evento publicado depois não pode se perder.
     */
    private Iterator<String> assinar() throws Exception {
        HttpRequest requisicao = HttpRequest.newBuilder(URI.create(url("/eventos")))
                .header("Accept", "text/event-stream").GET().build();
        HttpResponse<Stream<String>> resposta = http.sendAsync(requisicao, BodyHandlers.ofLines())
                .get(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS);
        assertThat(resposta.statusCode()).isEqualTo(200);
        assertThat(resposta.headers().firstValue("Content-Type")).hasValueSatisfying(
                tipo -> assertThat(tipo).startsWith("text/event-stream"));
        streamsAbertos.add(resposta.body());
        return resposta.body().iterator();
    }

    private record EventoRecebido(String nome, String dados) {
    }

    /** Lê o próximo evento (linhas {@code event:} e {@code data:}) numa thread própria, com prazo: nunca bloqueia. */
    private EventoRecebido proximoEvento(Iterator<String> linhas) throws Exception {
        return CompletableFuture.supplyAsync(() -> {
            String nome = null;
            while (linhas.hasNext()) {
                String linha = linhas.next();
                if (linha.startsWith("event:")) {
                    nome = linha.substring("event:".length()).trim();
                } else if (linha.startsWith("data:")) {
                    return new EventoRecebido(nome, linha.substring("data:".length()).trim());
                }
            }
            throw new IllegalStateException("O stream terminou sem evento.");
        }).orTimeout(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS).get();
    }

    private UUID chamadoAbertoDoCliente(UUID empresa, UUID cliente) {
        return conversas.chamadosAbertos(empresa).stream().filter(c -> cliente.equals(c.clienteId()))
                .map(ChamadoResumo::id).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("T39 chamado aberto e commitado chega ao stream SSE da empresa como CHAMADO_ABERTO")
    void deveReceberEventoChamadoAberto_quandoTransacaoConfirma() throws Exception {
        UUID empresa = lojaDemo();
        UUID cliente = cliente(empresa);
        Iterator<String> linhas = assinar();

        conversas.chamarAtendente(empresa, cliente, MotivoChamado.CLIENTE_PEDIU, null);

        EventoRecebido evento = proximoEvento(linhas);
        assertThat(evento.nome()).isEqualTo("CHAMADO_ABERTO");
        assertThat(JsonPath.<String>read(evento.dados(), "$.chamadoId"))
                .isEqualTo(chamadoAbertoDoCliente(empresa, cliente).toString());
        assertThat(JsonPath.<String>read(evento.dados(), "$.empresaId")).isEqualTo(empresa.toString());
        assertThat(JsonPath.<String>read(evento.dados(), "$.clienteId")).isEqualTo(cliente.toString());
    }

    @Test
    @DisplayName("T39b transação revertida não entrega evento (AFTER_COMMIT)")
    void deveNaoReceberEvento_quandoTransacaoReverte() throws Exception {
        UUID empresa = lojaDemo();
        UUID revertido = cliente(empresa);
        UUID confirmado = cliente(empresa);
        Iterator<String> linhas = assinar();

        transacao.executeWithoutResult(status -> {
            conversas.chamarAtendente(empresa, revertido, MotivoChamado.CLIENTE_PEDIU, null);
            status.setRollbackOnly();
        });
        conversas.chamarAtendente(empresa, confirmado, MotivoChamado.CLIENTE_PEDIU, null);

        // O stream é ordenado: se o evento do revertido existisse, chegaria antes do confirmado.
        EventoRecebido primeiro = proximoEvento(linhas);
        assertThat(JsonPath.<String>read(primeiro.dados(), "$.clienteId")).isEqualTo(confirmado.toString());
        assertThat(JsonPath.<String>read(primeiro.dados(), "$.chamadoId"))
                .isEqualTo(chamadoAbertoDoCliente(empresa, confirmado).toString());
        assertThat(conversas.chamadosAbertos(empresa)).noneMatch(c -> revertido.equals(c.clienteId()));
    }

    @Test
    @DisplayName("CA11 mensagem do cliente com a conversa em BOT chega ao stream como NOVA_MENSAGEM sem chamado")
    void deveReceberNovaMensagem_quandoClienteEscreveEmBot() throws Exception {
        UUID empresa = lojaDemo();
        UUID cliente = cliente(empresa);
        Iterator<String> linhas = assinar();

        EstadoConversa estado = conversas.registrarMensagemDoCliente(empresa, cliente, "oi");

        assertThat(estado).isEqualTo(EstadoConversa.BOT);
        EventoRecebido evento = proximoEvento(linhas);
        assertThat(evento.nome()).isEqualTo("NOVA_MENSAGEM");
        assertThat(JsonPath.<String>read(evento.dados(), "$.empresaId")).isEqualTo(empresa.toString());
        assertThat(JsonPath.<String>read(evento.dados(), "$.clienteId")).isEqualTo(cliente.toString());
        assertThat(JsonPath.<String>read(evento.dados(), "$.chamadoId")).isNull();
    }
}
