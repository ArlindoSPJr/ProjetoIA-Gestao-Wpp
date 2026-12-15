package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * T25: a V9 numera os pedidos que já existiam (por empresa, na ordem de criação, desempate pelo id) e inicia o
 * contador no maior número. Sem contexto Spring: o banco sobe até a V8, recebe os pedidos sem número e só então a V9
 * é aplicada.
 */
class PedidoMigracaoV9IT {

    private static final String DOCUMENTO_LOJA_DEMO = "11222333000181";
    private static final String DOCUMENTO_OUTRA_EMPRESA = "12345678000195";
    private static final Instant BASE = Instant.parse("2026-01-01T10:00:00Z");
    private static final UUID ID_MENOR = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID ID_MAIOR = UUID.fromString("ffffffff-0000-4000-8000-000000000002");

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    private static JdbcTemplate jdbc;
    private static UUID empresaA;
    private static UUID empresaB;
    private static UUID primeiroDeA;
    private static UUID segundoDeA;
    private static UUID terceiroDeA;
    private static UUID unicoDeB;

    @BeforeAll
    static void migrarPedidosExistentesComAV9() {
        POSTGRES.start();
        migrar("8");
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        empresaA = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = ?", UUID.class, DOCUMENTO_LOJA_DEMO);
        empresaB = jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento)
                VALUES ('Outra Loja LTDA', 'Outra Loja', ?) RETURNING id
                """, UUID.class, DOCUMENTO_OUTRA_EMPRESA);

        // Inseridos fora da ordem de criação. Os dois primeiros de A têm o mesmo criado_em e ids fixos, com o maior
        // id inserido primeiro: a ordem física é a errada, então só o desempate pelo id numera o menor como 1.
        terceiroDeA = pedidoSemNumero(empresaA, BASE.plusSeconds(60), null);
        segundoDeA = pedidoSemNumero(empresaA, BASE, ID_MAIOR);
        primeiroDeA = pedidoSemNumero(empresaA, BASE, ID_MENOR);
        unicoDeB = pedidoSemNumero(empresaB, BASE.plusSeconds(30), null);

        migrar(null);
    }

    @AfterAll
    static void pararBanco() {
        POSTGRES.stop();
    }

    private static void migrar(String alvo) {
        var configuracao = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration", "classpath:db/demo");
        if (alvo != null) {
            configuracao.target(alvo);
        }
        configuracao.load().migrate();
    }

    /**
     * Pedido com cliente, carrinho e formas próprios da empresa (o índice de aguardando exige cliente distinto).
     * {@code id} nulo = gerado pelo banco.
     */
    private static UUID pedidoSemNumero(UUID empresa, Instant criadoEm, UUID id) {
        UUID cliente = jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
        UUID carrinho = jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'ABERTO') RETURNING id",
                UUID.class, empresa, cliente);
        UUID entrega = jdbc.queryForObject(
                "INSERT INTO forma_entrega (empresa_id, nome, exige_endereco) VALUES (?, ?, false) RETURNING id",
                UUID.class, empresa, "entrega-" + UUID.randomUUID());
        UUID pagamento = jdbc.queryForObject(
                "INSERT INTO forma_pagamento (empresa_id, nome) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "pagamento-" + UUID.randomUUID());
        return jdbc.queryForObject("""
                INSERT INTO pedido (id, empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id,
                                    status, criado_em)
                VALUES (coalesce(?::uuid, gen_random_uuid()), ?, ?, ?, ?, ?, 'AGUARDANDO_VALIDACAO', ?) RETURNING id
                """, UUID.class, id, empresa, cliente, carrinho, entrega, pagamento, Timestamp.from(criadoEm));
    }

    private static int numeroDo(UUID pedido) {
        return jdbc.queryForObject("SELECT numero FROM pedido WHERE id = ?", Integer.class, pedido);
    }

    @Test
    @DisplayName("T25 numera por empresa pela ordem de criação, com desempate pelo id")
    void deveNumerarPorEmpresaPelaOrdemDeCriacao_quandoMigrationAplicadaComPedidosExistentes() {
        assertThat(numeroDo(primeiroDeA)).isEqualTo(1);
        assertThat(numeroDo(segundoDeA)).isEqualTo(2);
        assertThat(numeroDo(terceiroDeA)).isEqualTo(3);
        assertThat(numeroDo(unicoDeB)).isEqualTo(1);
    }

    @Test
    @DisplayName("T25 contador de cada empresa começa no maior número")
    void deveIniciarContadorNoMaiorNumero_quandoMigrationAplicadaComPedidosExistentes() {
        Map<UUID, Integer> contadores = new HashMap<>();
        jdbc.query("SELECT empresa_id, ultimo_numero FROM pedido_contador",
                rs -> {
                    contadores.put(rs.getObject("empresa_id", UUID.class), rs.getInt("ultimo_numero"));
                });

        assertThat(contadores).containsEntry(empresaA, 3).containsEntry(empresaB, 1).hasSize(2);
    }
}
