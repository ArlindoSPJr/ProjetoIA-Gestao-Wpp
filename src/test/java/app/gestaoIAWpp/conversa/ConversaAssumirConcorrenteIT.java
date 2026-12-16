package app.gestaoIAWpp.conversa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Concorrência do "assumir" (T16, CA08, T16b): dois atendentes assumem a mesma conversa ao mesmo tempo, em transações
 * separadas e commitadas de verdade, por isso este IT não é {@code @Transactional}. O UPDATE condicional garante um
 * vencedor só. O {@link #limpar} apaga tudo o que o teste gravou, mesmo se uma asserção falhar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ConversaAssumirConcorrenteIT {

    private static final int TIMEOUT_SEGUNDOS = 30;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ConversaService conversas;

    @Autowired
    TransactionTemplate transacao;

    private final List<UUID> clientesCriados = new ArrayList<>();

    /** Desfaz em ordem segura para as chaves estrangeiras (o chamado sai junto com a conversa, em cascata). */
    @AfterEach
    void limpar() {
        for (UUID cliente : clientesCriados) {
            jdbc.update("DELETE FROM conversa WHERE cliente_id = ?", cliente);
            jdbc.update("DELETE FROM cliente WHERE id = ?", cliente);
        }
    }

    @Test
    @DisplayName("T16 dois assumir simultâneos: um responde 204, o outro 409, e a conversa fica HUMANO com o chamado ATENDIDO")
    void deveResponderUmaVez204EUmaVez409_quandoDoisAssumirSimultaneos() throws Exception {
        var banco = new BancoDeConversa(jdbc);
        UUID loja = banco.lojaDemo();
        UUID cliente = banco.cliente(loja);
        clientesCriados.add(cliente);
        UUID conversa = banco.conversa(loja, cliente, "AGUARDANDO_HUMANO", null);
        UUID chamado = banco.chamado(loja, conversa, null, "ABERTO");

        CyclicBarrier largada = new CyclicBarrier(2);
        Callable<Integer> assumir = () -> {
            largada.await(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS);
            return mvc.perform(post("/api/conversas/{conversaId}/assumir", conversa)).andReturn().getResponse()
                    .getStatus();
        };
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> primeiro = executor.submit(assumir);
            Future<Integer> segundo = executor.submit(assumir);

            List<Integer> statuses = new ArrayList<>(List.of(primeiro.get(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS),
                    segundo.get(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS)));
            statuses.sort(null);
            assertThat(statuses).containsExactly(204, 409);
        } finally {
            executor.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT estado FROM conversa WHERE id = ?", String.class, conversa))
                .isEqualTo("HUMANO");
        assertThat(jdbc.queryForObject("SELECT status FROM chamado WHERE id = ?", String.class, chamado))
                .isEqualTo("ATENDIDO");
    }

    @Test
    @DisplayName("T16b mensagem do cliente em andamento não desfaz o assumir: a conversa fica HUMANO e sem chamado aberto")
    void deveManterHumano_quandoMensagemDoClienteEstaEmAndamentoQuandoAssumir() throws Exception {
        var banco = new BancoDeConversa(jdbc);
        UUID loja = banco.lojaDemo();
        UUID cliente = banco.cliente(loja);
        clientesCriados.add(cliente);
        UUID conversa = banco.conversa(loja, cliente, "AGUARDANDO_HUMANO", null);
        UUID chamado = banco.chamado(loja, conversa, null, "ABERTO");

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> assumir = transacao.execute(status -> {
                // A mensagem lê a conversa e segura a trava da linha até o commit desta transação.
                conversas.registrarMensagemDoCliente(loja, cliente, "oi");
                Future<?> concorrente = executor.submit(() -> conversas.assumir(loja, conversa));
                try {
                    // Com a trava o assumir espera; sem ela termina na hora e a escrita velha o desfaria depois.
                    concorrente.get(1, TimeUnit.SECONDS);
                } catch (TimeoutException esperado) {
                    // esperado: o assumir está bloqueado pela trava
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                return concorrente;
            });

            assumir.get(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT estado FROM conversa WHERE id = ?", String.class, conversa))
                .isEqualTo("HUMANO");
        assertThat(jdbc.queryForObject("SELECT status FROM chamado WHERE id = ?", String.class, chamado))
                .isEqualTo("ATENDIDO");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM chamado WHERE conversa_id = ? AND status = 'ABERTO'",
                Integer.class, conversa)).isZero();
    }
}
