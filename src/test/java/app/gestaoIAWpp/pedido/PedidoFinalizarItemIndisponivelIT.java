package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.gestaoIAWpp.TestcontainersConfiguration;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A recusa do finalizar por item fora de venda não desfaz a remoção do item (T75, CA15, RN16). O finalizar commita de
 * verdade, por isso este IT não é {@code @Transactional}; o {@link #limpar} desfaz o que o teste gravou.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PedidoFinalizarItemIndisponivelIT {

    @Autowired
    PedidoService service;

    @Autowired
    CarrinhoService carrinho;

    @Autowired
    JdbcTemplate jdbc;

    private UUID cliente;
    private UUID variante;
    private Integer estoqueOriginal;

    @AfterEach
    void limpar() {
        jdbc.update("DELETE FROM carrinho WHERE cliente_id = ?", cliente);
        jdbc.update("DELETE FROM cliente WHERE id = ?", cliente);
        jdbc.update("UPDATE variante SET quantidade_estoque = ?, ativo = true WHERE id = ?", estoqueOriginal, variante);
    }

    @Test
    @DisplayName("T75 o item indisponível sai do carrinho e o estoque volta mesmo com o finalizar recusado")
    void deveManterARemocao_quandoFinalizarRecusaItemIndisponivel() {
        UUID loja = jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
        variante = jdbc.queryForObject("""
                SELECT v.id FROM variante v JOIN produto p ON p.id = v.produto_id
                WHERE p.nome = 'Camisa Básica' ORDER BY v.quantidade_estoque DESC LIMIT 1
                """, UUID.class);
        estoqueOriginal = estoqueDaVariante();
        cliente = jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, loja, "u-" + UUID.randomUUID());
        carrinho.adicionar(loja, cliente, variante, 2);
        jdbc.update("UPDATE variante SET ativo = false WHERE id = ?", variante);

        assertThatThrownBy(() -> service.finalizar(loja, cliente, new NovoPedido(null, null, null)))
                .isInstanceOf(ItensIndisponiveisException.class);

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM item_carrinho i JOIN carrinho c ON c.id = i.carrinho_id WHERE c.cliente_id = ?
                """, Integer.class, cliente)).isZero();
        assertThat(estoqueDaVariante()).isEqualTo(estoqueOriginal);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pedido WHERE cliente_id = ?", Integer.class, cliente))
                .isZero();
    }

    private int estoqueDaVariante() {
        return jdbc.queryForObject("SELECT quantidade_estoque FROM variante WHERE id = ?", Integer.class, variante);
    }
}
