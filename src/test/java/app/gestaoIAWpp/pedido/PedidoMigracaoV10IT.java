package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * T44: a V10 converte os carrinhos dos pedidos que já existiam, aceita o chamado {@code ENCERRADO} e limita o frete.
 * Sem contexto Spring: o banco sobe até a V9, recebe um pedido com carrinho {@code ABERTO} e só então a V10 é aplicada.
 */
class PedidoMigracaoV10IT {

    private static final String DOCUMENTO_LOJA_DEMO = "11222333000181";

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    private static JdbcTemplate jdbc;
    private static UUID empresa;
    private static UUID carrinhoDoPedido;
    private static UUID carrinhoSemPedido;
    private static UUID pedido;
    private static UUID clienteDoPedido;

    @BeforeAll
    static void migrarPedidoExistenteComAV10() {
        POSTGRES.start();
        migrar("9");
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        empresa = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = ?", UUID.class, DOCUMENTO_LOJA_DEMO);
        clienteDoPedido = novoCliente();
        carrinhoDoPedido = novoCarrinhoAberto(clienteDoPedido);
        carrinhoSemPedido = novoCarrinhoAberto(novoCliente());
        pedido = novoPedido(clienteDoPedido, carrinhoDoPedido);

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

    private static UUID novoCliente() {
        return jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
    }

    private static UUID novoCarrinhoAberto(UUID cliente) {
        return jdbc.queryForObject(
                "INSERT INTO carrinho (empresa_id, cliente_id, status) VALUES (?, ?, 'ABERTO') RETURNING id",
                UUID.class, empresa, cliente);
    }

    private static UUID novoPedido(UUID cliente, UUID carrinho) {
        UUID entrega = jdbc.queryForObject(
                "INSERT INTO forma_entrega (empresa_id, nome, exige_endereco) VALUES (?, ?, false) RETURNING id",
                UUID.class, empresa, "entrega-" + UUID.randomUUID());
        UUID pagamento = jdbc.queryForObject(
                "INSERT INTO forma_pagamento (empresa_id, nome) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "pagamento-" + UUID.randomUUID());
        return jdbc.queryForObject("""
                INSERT INTO pedido (empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id, status,
                                    numero)
                VALUES (?, ?, ?, ?, ?, 'AGUARDANDO_VALIDACAO', 1) RETURNING id
                """, UUID.class, empresa, cliente, carrinho, entrega, pagamento);
    }

    private static String statusDo(UUID carrinho) {
        return jdbc.queryForObject("SELECT status FROM carrinho WHERE id = ?", String.class, carrinho);
    }

    private static void gravarFrete(String frete) {
        jdbc.update("UPDATE pedido SET frete = ?::numeric WHERE id = ?", frete, pedido);
    }

    @Test
    @DisplayName("T44 converte o carrinho do pedido existente e não toca o carrinho sem pedido")
    void deveConverterSoOCarrinhoDoPedido_quandoMigrationAplicadaComPedidoExistente() {
        assertThat(statusDo(carrinhoDoPedido)).isEqualTo("CONVERTIDO");
        assertThat(statusDo(carrinhoSemPedido)).isEqualTo("ABERTO");
    }

    @Test
    @DisplayName("T44 o pedido existente fica sem frete e sem valor total")
    void deveDeixarFreteEValorTotalNulos_quandoPedidoJaExistia() {
        assertThat(jdbc.queryForObject("SELECT frete IS NULL AND valor_total IS NULL FROM pedido WHERE id = ?",
                Boolean.class, pedido)).isTrue();
    }

    @Test
    @DisplayName("T44 aceita chamado ENCERRADO")
    void deveAceitarChamadoEncerrado_quandoMigrationAplicada() {
        UUID conversa = jdbc.queryForObject(
                "INSERT INTO conversa (empresa_id, cliente_id, estado) VALUES (?, ?, 'BOT') RETURNING id",
                UUID.class, empresa, clienteDoPedido);

        int linhas = jdbc.update(
                "INSERT INTO chamado (empresa_id, conversa_id, pedido_id, status) VALUES (?, ?, ?, 'ENCERRADO')",
                empresa, conversa, pedido);

        assertThat(linhas).isEqualTo(1);
    }

    @Test
    @DisplayName("T44 recusa status de chamado fora da lista")
    void deveRecusarStatusDeChamadoDesconhecido_quandoMigrationAplicada() {
        UUID conversa = jdbc.queryForObject(
                "INSERT INTO conversa (empresa_id, cliente_id, estado) VALUES (?, ?, 'HUMANO') RETURNING id",
                UUID.class, empresa, novoCliente());

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO chamado (empresa_id, conversa_id, status) VALUES (?, ?, 'EXPIRADO')", empresa, conversa))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("T44 aceita frete nos dois limites e recusa logo fora deles")
    void deveLimitarOFreteDeZeroAte99999e99_quandoMigrationAplicada() {
        gravarFrete("0.00");
        gravarFrete("99999.99");
        assertThat(jdbc.queryForObject("SELECT frete FROM pedido WHERE id = ?", BigDecimal.class, pedido))
                .isEqualByComparingTo("99999.99");

        assertThatThrownBy(() -> gravarFrete("-0.01")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> gravarFrete("100000.00")).isInstanceOf(DataIntegrityViolationException.class);
        // O pedido é compartilhado entre os testes: volta ao estado da migration para não depender da ordem.
        jdbc.update("UPDATE pedido SET frete = NULL WHERE id = ?", pedido);
    }
}
