package app.gestaoIAWpp.conversa;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Linhas de apoio por JDBC para os ITs do módulo conversa: empresa, cliente, conversa, pedido e chamado. */
final class BancoDeConversa {

    static final String DOCUMENTO_LOJA_DEMO = "11222333000181";
    static final String DOCUMENTO_OUTRA_EMPRESA = "12345678000195";

    private final JdbcTemplate jdbc;

    BancoDeConversa(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A empresa do documento; cria só se ainda não existir (a Loja Demo vem do seed). */
    UUID empresa(String documento) {
        return jdbc.queryForObject("""
                INSERT INTO empresa (razao_social, nome_fantasia, documento)
                VALUES ('Loja LTDA', 'Loja', ?)
                ON CONFLICT (documento) DO UPDATE SET documento = excluded.documento RETURNING id
                """, UUID.class, documento);
    }

    UUID lojaDemo() {
        return empresa(DOCUMENTO_LOJA_DEMO);
    }

    UUID cliente(UUID empresa) {
        return jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
    }

    UUID conversa(UUID empresa, UUID cliente) {
        return jdbc.queryForObject(
                "INSERT INTO conversa (empresa_id, cliente_id, estado) VALUES (?, ?, 'BOT') RETURNING id",
                UUID.class, empresa, cliente);
    }

    /** Pedido do cliente com carrinho aberto e formas de entrega e pagamento próprias da empresa. */
    UUID pedido(UUID empresa, UUID cliente) {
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
                INSERT INTO pedido (empresa_id, cliente_id, carrinho_id, forma_entrega_id, forma_pagamento_id, status,
                                    numero)
                VALUES (?, ?, ?, ?, ?, 'AGUARDANDO_VALIDACAO', (SELECT coalesce(max(numero), 0) + 1 FROM pedido WHERE empresa_id = ?)) RETURNING id
                """, UUID.class, empresa, cliente, carrinho, entrega, pagamento, empresa);
    }

    UUID chamado(UUID empresa, UUID conversa, UUID pedido, String status) {
        return jdbc.queryForObject("""
                INSERT INTO chamado (empresa_id, conversa_id, pedido_id, status)
                VALUES (?, ?, ?, ?) RETURNING id
                """, UUID.class, empresa, conversa, pedido, status);
    }
}
