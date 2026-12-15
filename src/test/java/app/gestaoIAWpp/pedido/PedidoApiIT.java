package app.gestaoIAWpp.pedido;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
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
 * Contrato HTTP de {@code GET /api/pedidos} (RN04b, RN12, RN13, CA20): aplicação inteira, SQL real e PostgreSQL via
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
    @DisplayName("T33 devolve só os pedidos da empresa atual quando os ids são de duas empresas")
    void deveDevolverSoPedidosDaEmpresa_quandoIdsSaoDeDuasEmpresas() throws Exception {
        UUID daLoja = pedido(lojaDemo(), 7001, "Retirada IT", "Pix IT");
        UUID deOutra = pedido(outraEmpresa(), 7001, "Entrega Outra", "Cartão Outra");

        mvc.perform(get("/api/pedidos").param("id", daLoja.toString()).param("id", deOutra.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(daLoja.toString()))
                .andExpect(jsonPath("$[0].numero").value(7001))
                .andExpect(jsonPath("$[0].status").value("AGUARDANDO_VALIDACAO"))
                .andExpect(jsonPath("$[0].formaEntrega").value("Retirada IT"))
                .andExpect(jsonPath("$[0].formaPagamento").value("Pix IT"))
                .andExpect(jsonPath("$[0]", aMapWithSize(5)))
                .andExpect(jsonPath("$[0]", not(hasKey("endereco"))));
    }

    @Test
    @DisplayName("devolve lista vazia quando só há id de outra empresa")
    void deveDevolverVazio_quandoSoHaIdDeOutraEmpresa() throws Exception {
        UUID deOutra = pedido(outraEmpresa(), 7002, "Entrega Outra", "Cartão Outra");

        mvc.perform(get("/api/pedidos").param("id", deOutra.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("devolve lista vazia quando nenhum id é informado")
    void deveDevolverVazio_quandoNenhumId() throws Exception {
        mvc.perform(get("/api/pedidos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("devolve lista vazia quando os ids vêm sem valor")
    void deveDevolverVazio_quandoIdsSemValor() throws Exception {
        mvc.perform(get("/api/pedidos").param("id", ","))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("ignora id inexistente e devolve o id repetido uma vez só")
    void deveIgnorarIdInexistenteERepetido_quandoIdsNaoBatemComPedidosDaEmpresa() throws Exception {
        UUID daLoja = pedido(lojaDemo(), 7003, "Retirada IT", "Pix IT");

        mvc.perform(get("/api/pedidos").param("id", daLoja.toString()).param("id", UUID.randomUUID().toString())
                .param("id", daLoja.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(daLoja.toString()));
    }

    @Test
    @DisplayName("T33 responde 400 com erro fixo quando o id é malformado")
    void deveResponder400ComErro_quandoIdMalformado() throws Exception {
        mvc.perform(get("/api/pedidos").param("id", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id inválido."));
    }
}
