package app.gestaoIAWpp.pedido;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Concorrência do cancelar (T43, CA10, RN08, D01): dois cancelamentos do mesmo pedido ao mesmo tempo, em transações
 * separadas e commitadas de verdade, por isso este IT não é {@code @Transactional}. O {@code UPDATE} condicional do
 * pedido dá um vencedor só, então o estoque volta uma vez só. O {@link #limpar} desfaz tudo o que o teste gravou,
 * mesmo se uma asserção falhar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PedidoCancelarConcorrenteIT {

    private static final int TIMEOUT_SEGUNDOS = 30;
    private static final int QUANTIDADE = 2;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private UUID cliente;
    private UUID carrinho;
    private UUID entrega;
    private UUID pagamento;
    private UUID variante;
    private Integer estoqueOriginal;

    /** Desfaz em ordem segura para as chaves estrangeiras; a conversa nasce no listener do cancelamento. */
    @AfterEach
    void limpar() {
        if (cliente == null) {
            return;
        }
        jdbc.update("DELETE FROM conversa WHERE cliente_id = ?", cliente);
        jdbc.update("DELETE FROM pedido WHERE cliente_id = ?", cliente);
        jdbc.update("DELETE FROM carrinho WHERE id = ?", carrinho);
        jdbc.update("DELETE FROM forma_entrega WHERE id = ?", entrega);
        jdbc.update("DELETE FROM forma_pagamento WHERE id = ?", pagamento);
        jdbc.update("DELETE FROM cliente WHERE id = ?", cliente);
        jdbc.update("UPDATE variante SET quantidade_estoque = ? WHERE id = ?", estoqueOriginal, variante);
    }

    private UUID pedidoAguardandoValidacao() {
        UUID loja = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
        variante = jdbc.queryForObject("""
                SELECT v.id FROM variante v JOIN produto p ON p.id = v.produto_id
                WHERE p.nome = 'Camisa Básica' ORDER BY v.quantidade_estoque DESC LIMIT 1
                """, UUID.class);
        estoqueOriginal = estoqueDaVariante();
        cliente = jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, loja, "u-" + UUID.randomUUID());
        carrinho = jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'CONVERTIDO') RETURNING id",
                UUID.class, loja, cliente);
        jdbc.update("INSERT INTO item_carrinho (carrinho_id, variante_id, quantidade) VALUES (?, ?, ?)", carrinho,
                variante, QUANTIDADE);
        entrega = jdbc.queryForObject(
                "INSERT INTO forma_entrega (empresa_id, nome, exige_endereco) VALUES (?, ?, false) RETURNING id",
                UUID.class, loja, "entrega-" + UUID.randomUUID());
        pagamento = jdbc.queryForObject(
                "INSERT INTO forma_pagamento (empresa_id, nome) VALUES (?, ?) RETURNING id", UUID.class, loja,
                "pagamento-" + UUID.randomUUID());
        return jdbc.queryForObject("""
                INSERT INTO pedido (empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id, status,
                                    numero)
                VALUES (?, ?, ?, ?, ?, 'AGUARDANDO_VALIDACAO', (SELECT coalesce(max(numero), 0) + 1 FROM pedido
                                                                WHERE empresa_id = ?))
                RETURNING id
                """, UUID.class, loja, cliente, carrinho, entrega, pagamento, loja);
    }

    private int estoqueDaVariante() {
        return jdbc.queryForObject("SELECT quantidade_estoque FROM variante WHERE id = ?", Integer.class, variante);
    }

    @Test
    @DisplayName("T43 dois cancelamentos simultâneos: um responde 200, o outro 409, e o estoque volta uma vez só")
    void deveResponderUmaVez200EUmaVez409EDevolverEstoqueUmaVez_quandoDoisCancelamentosSimultaneos()
            throws Exception {
        UUID pedido = pedidoAguardandoValidacao();

        CyclicBarrier largada = new CyclicBarrier(2);
        Callable<Integer> cancelar = () -> {
            largada.await(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS);
            return mvc.perform(post("/api/pedidos/{id}/cancelar", pedido)).andReturn().getResponse().getStatus();
        };
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> primeiro = executor.submit(cancelar);
            Future<Integer> segundo = executor.submit(cancelar);

            List<Integer> statuses = new ArrayList<>(List.of(primeiro.get(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS),
                    segundo.get(TIMEOUT_SEGUNDOS, TimeUnit.SECONDS)));
            statuses.sort(null);
            assertThat(statuses).containsExactly(200, 409);
        } finally {
            executor.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT status FROM pedido WHERE id = ?", String.class, pedido))
                .isEqualTo("CANCELADO");
        assertThat(jdbc.queryForObject("SELECT status FROM carrinho WHERE id = ?", String.class, carrinho))
                .isEqualTo("ABANDONADO");
        assertThat(estoqueDaVariante()).isEqualTo(estoqueOriginal + QUANTIDADE);
    }
}
