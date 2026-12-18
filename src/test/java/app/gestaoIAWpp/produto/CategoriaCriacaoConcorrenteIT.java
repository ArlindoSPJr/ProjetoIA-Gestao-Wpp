package app.gestaoIAWpp.produto;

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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T11 (CA02, D14): duas criações da mesma categoria ao mesmo tempo, em transações separadas e commitadas de verdade
 * (por isso não é {@code @Transactional}). O {@code UNIQUE (empresa_id, nome_normalizado)} dá um vencedor só.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CategoriaCriacaoConcorrenteIT {

    private static final int TIMEOUT_SEGUNDOS = 30;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @AfterEach
    void limpar() {
        jdbc.update("DELETE FROM categoria WHERE nome_normalizado = 'blusas'");
    }

    @Test
    @DisplayName("T11 duas criações simultâneas do mesmo nome: uma responde 201 e a outra 409, e fica uma categoria só")
    void deveResponderUmaVez201EUmaVez409_quandoDuasCriacoesSimultaneasDoMesmoNome() throws Exception {
        CyclicBarrier largada = new CyclicBarrier(2);
        Callable<Integer> criar = () -> {
            largada.await(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS);
            return mvc.perform(post("/api/categorias").contentType(MediaType.APPLICATION_JSON).content("{\"nome\":\"Blusas\"}"))
                    .andReturn().getResponse().getStatus();
        };
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> primeira = executor.submit(criar);
            Future<Integer> segunda = executor.submit(criar);

            List<Integer> statuses = new ArrayList<>(List.of(primeira.get(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS),
                    segunda.get(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS)));
            statuses.sort(null);
            assertThat(statuses).containsExactly(201, 409);
        } finally {
            executor.shutdownNow();
        }

        UUID loja = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM categoria WHERE empresa_id = ? AND nome = 'Blusas'",
                Integer.class, loja)).isEqualTo(1);
    }
}
