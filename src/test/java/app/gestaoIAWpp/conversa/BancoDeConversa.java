package app.gestaoIAWpp.conversa;

import java.time.OffsetDateTime;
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

    /** Cliente com os dados que o cartão do quadro mostra; o telefone, se houver, tem de ter de 10 a 15 dígitos. */
    UUID cliente(UUID empresa, String nome, String nomePerfil, String telefone) {
        return jdbc.queryForObject("""
                INSERT INTO cliente (empresa_id, user_id, nome, nome_perfil, telefone)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, UUID.class, empresa, "u-" + UUID.randomUUID(), nome, nomePerfil, telefone);
    }

    UUID conversa(UUID empresa, UUID cliente) {
        return jdbc.queryForObject(
                "INSERT INTO conversa (empresa_id, cliente_id, estado) VALUES (?, ?, 'BOT') RETURNING id",
                UUID.class, empresa, cliente);
    }

    /** Conversa no estado dado; {@code ultimaMensagemClienteEm} é o que define se a coluna BOT a mostra. */
    UUID conversa(UUID empresa, UUID cliente, String estado, OffsetDateTime ultimaMensagemClienteEm) {
        return jdbc.queryForObject("""
                INSERT INTO conversa (empresa_id, cliente_id, estado, ultima_mensagem_cliente_em)
                VALUES (?, ?, ?, ?) RETURNING id
                """, UUID.class, empresa, cliente, estado, ultimaMensagemClienteEm);
    }

    /** Mensagem com data explícita: o {@code now()} do banco empata dentro de uma transação só. */
    void mensagem(UUID conversa, String autor, String texto, OffsetDateTime criadoEm) {
        jdbc.update("INSERT INTO mensagem_conversa (conversa_id, autor, texto, criado_em) VALUES (?, ?, ?, ?)",
                conversa, autor, texto, criadoEm);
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

    /** Chamado com data explícita (o {@code now()} do banco empata dentro de uma transação só). */
    UUID chamado(UUID empresa, UUID conversa, UUID pedido, String status, OffsetDateTime criadoEm) {
        return jdbc.queryForObject("""
                INSERT INTO chamado (empresa_id, conversa_id, pedido_id, status, criado_em)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, UUID.class, empresa, conversa, pedido, status, criadoEm);
    }

    /** Um motivo do chamado; {@code ordem} é a posição em que o painel o lista. */
    void motivo(UUID chamado, int ordem, String motivo) {
        jdbc.update("INSERT INTO chamado_motivo (chamado_id, ordem, motivo) VALUES (?, ?, ?)", chamado, ordem, motivo);
    }
}
