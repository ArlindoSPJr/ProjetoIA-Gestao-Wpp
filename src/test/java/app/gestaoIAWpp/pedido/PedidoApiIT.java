package app.gestaoIAWpp.pedido;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contrato HTTP de {@code GET /api/pedidos/{id}} (RN04b, RN12, RN13, CA20): aplicação inteira, SQL real e PostgreSQL via
 * Testcontainers. O MockMvc roda na thread do teste, então o JDBC do teste e o controller enxergam os mesmos dados e
 * tudo reverte no fim ({@code @Transactional}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class PedidoApiIT {

    private static final String DOCUMENTO_OUTRA_EMPRESA = "12345678000195";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
    }

    private UUID outraEmpresa() {
        return jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento)
                VALUES ('Outra LTDA', 'Outra', ?) RETURNING id
                """, UUID.class, DOCUMENTO_OUTRA_EMPRESA);
    }

    /** Pedido AGUARDANDO_VALIDACAO com cliente, carrinho e formas próprias da empresa; o numero é explícito. */
    private UUID pedido(UUID empresa, int numero, String entrega, String pagamento) {
        UUID cliente = jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
        UUID carrinho = jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'ABERTO') RETURNING id",
                UUID.class, empresa, cliente);
        UUID formaEntrega = jdbc.queryForObject(
                "INSERT INTO forma_entrega (empresa_id, nome, exige_endereco) VALUES (?, ?, false) RETURNING id",
                UUID.class, empresa, entrega);
        UUID formaPagamento = jdbc.queryForObject(
                "INSERT INTO forma_pagamento (empresa_id, nome) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, pagamento);
        return jdbc.queryForObject("""
                INSERT INTO pedido (empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id, status,
                                    numero)
                VALUES (?, ?, ?, ?, ?, 'AGUARDANDO_VALIDACAO', ?) RETURNING id
                """, UUID.class, empresa, cliente, carrinho, formaEntrega, formaPagamento, numero);
    }

    @Test
    @DisplayName("T33 devolve 200 com número, status e formas quando o pedido é da empresa atual")
    void deveDevolverOPedido_quandoPedidoDaEmpresa() throws Exception {
        UUID daLoja = pedido(lojaDemo(), 7001, "Retirada IT", "Pix IT");

        mvc.perform(get("/api/pedidos/{id}", daLoja))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(daLoja.toString()))
                .andExpect(jsonPath("$.numero").value(7001))
                .andExpect(jsonPath("$.status").value("AGUARDANDO_VALIDACAO"))
                .andExpect(jsonPath("$.formaEntrega").value("Retirada IT"))
                .andExpect(jsonPath("$.formaPagamento").value("Pix IT"))
                .andExpect(jsonPath("$", hasKey("endereco")))
                .andExpect(jsonPath("$.endereco").value(nullValue()));
    }

    @Test
    @DisplayName("T33 responde 404 com erro fixo quando o pedido é de outra empresa")
    void deveResponder404ComErro_quandoPedidoDeOutraEmpresa() throws Exception {
        UUID deOutra = pedido(outraEmpresa(), 7002, "Entrega Outra", "Cartão Outra");

        mvc.perform(get("/api/pedidos/{id}", deOutra))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Pedido não encontrado."));
    }

    @Test
    @DisplayName("T33 responde 404 com o mesmo erro quando o id não existe")
    void deveResponder404ComErro_quandoIdInexistente() throws Exception {
        mvc.perform(get("/api/pedidos/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Pedido não encontrado."));
    }

    @Test
    @DisplayName("T33 responde 400 com erro fixo, sem ecoar a entrada, quando o id é malformado")
    void deveResponder400ComErro_quandoIdMalformado() throws Exception {
        mvc.perform(get("/api/pedidos/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id inválido."));
    }
}
