package app.gestaoIAWpp.conversa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import app.gestaoIAWpp.pedido.Endereco;
import app.gestaoIAWpp.pedido.NovoPedido;
import app.gestaoIAWpp.pedido.PedidoResumo;
import app.gestaoIAWpp.pedido.PedidoService;
import app.gestaoIAWpp.produto.ProdutoService;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Fluxo pedido -> chamado: vive no pacote da conversa para enxergar o serviço sem tornar o listener público. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = NONE)
@RecordApplicationEvents
@Import({TestcontainersConfiguration.class, ConversaService.class, PedidoService.class, CarrinhoService.class,
        ProdutoService.class})
class ConversaPedidoIT {

    @Autowired
    PedidoService pedidos;

    @Autowired
    CarrinhoService carrinho;

    @MockitoSpyBean
    ConversaService conversaService;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @Autowired
    ApplicationEvents eventos;

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
    }

    /** Cliente da Loja Demo com uma unidade da Camisa Básica de maior estoque no carrinho. */
    private UUID clienteComCarrinho(UUID empresa) {
        UUID cliente = jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
        UUID variante = jdbc.queryForObject("""
                SELECT v.id FROM variante v JOIN produto p ON p.id = v.produto_id
                WHERE p.nome = 'Camisa Básica' ORDER BY v.quantidade_estoque DESC LIMIT 1
                """, UUID.class);
        carrinho.adicionar(empresa, cliente, variante, 1);
        return cliente;
    }

    private NovoPedido pedidoCompleto(UUID empresa) {
        UUID entrega = jdbc.queryForObject(
                "SELECT id FROM forma_entrega WHERE empresa_id = ? AND nome = 'Entrega própria'", UUID.class, empresa);
        UUID pagamento = jdbc.queryForObject("SELECT id FROM forma_pagamento WHERE empresa_id = ? AND nome = 'Pix'",
                UUID.class, empresa);
        Endereco endereco = new Endereco("01310-100", "Avenida Paulista", "1000", null, "Bela Vista", "São Paulo",
                "SP");
        return new NovoPedido(entrega, endereco, pagamento);
    }

    private int contar(String tabela, UUID cliente) {
        return jdbc.queryForObject("SELECT count(*) FROM " + tabela + " WHERE cliente_id = ?", Integer.class,
                cliente);
    }

    private int enderecosDoCliente(UUID cliente) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM pedido_endereco e JOIN pedido p ON p.id = e.pedido_id WHERE p.cliente_id = ?
                """, Integer.class, cliente);
    }

    @Test
    @DisplayName("T16 pedido completo grava pedido, endereço, chamado PEDIDO_FINALIZADO e conversa AGUARDANDO_HUMANO")
    void deveGravarPedidoEnderecoChamadoEConversa_quandoPedidoCompleto() {
        UUID empresa = lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);

        PedidoResumo resumo = pedidos.finalizar(empresa, cliente, pedidoCompleto(empresa));
        em.flush();

        assertThat(jdbc.queryForObject("SELECT status FROM pedido WHERE id = ?", String.class, resumo.id()))
                .isEqualTo("AGUARDANDO_VALIDACAO");
        assertThat(enderecosDoCliente(cliente)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM carrinho WHERE cliente_id = ?", String.class, cliente))
                .isEqualTo("ABERTO");
        assertThat(jdbc.queryForList("SELECT estado FROM conversa WHERE cliente_id = ?", String.class, cliente))
                .containsExactly("AGUARDANDO_HUMANO");
        Map<String, Object> chamado = jdbc.queryForMap("""
                SELECT ch.id, ch.status, ch.pedido_id FROM chamado ch JOIN conversa c ON c.id = ch.conversa_id
                WHERE c.cliente_id = ?
                """, cliente);
        assertThat(chamado).containsEntry("status", "ABERTO").containsEntry("pedido_id", resumo.id());
        assertThat(jdbc.queryForList("SELECT motivo FROM chamado_motivo WHERE chamado_id = ?", String.class,
                chamado.get("id"))).containsExactly("PEDIDO_FINALIZADO");
        assertThat(eventos.stream(EventoAtendimento.class).toList()).containsExactly(new EventoAtendimento(
                TipoEventoAtendimento.CHAMADO_ABERTO, empresa, cliente, (UUID) chamado.get("id")));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("T17 falha ao abrir o chamado desfaz o pedido e o endereço já gravados (mesma transação)")
    void deveDesfazerOPedido_quandoAberturaDoChamadoFalha() {
        // Sem a transação do teste: o finalizar abre e desfaz a transação de verdade (o que ele grava é commitado ou
        // revertido), então o que sobra do preparo é limpo no finally.
        UUID empresa = lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        UUID variante = jdbc.queryForObject("""
                SELECT i.variante_id FROM item_carrinho i JOIN carrinho c ON c.id = i.carrinho_id
                WHERE c.cliente_id = ?
                """, UUID.class, cliente);
        NovoPedido novo = pedidoCompleto(empresa);
        AtomicInteger pedidosNoBancoNaFalha = new AtomicInteger(-1);
        AtomicInteger enderecosNoBancoNaFalha = new AtomicInteger(-1);
        // O flush leva o pedido e o endereço ao banco antes da falha: sem ele a prova seria vazia.
        doAnswer(invocacao -> {
            em.flush();
            pedidosNoBancoNaFalha.set(contar("pedido", cliente));
            enderecosNoBancoNaFalha.set(enderecosDoCliente(cliente));
            throw new IllegalStateException("falha ao abrir o chamado");
        }).when(conversaService).chamarAtendente(any(), any(), any(), any());
        try {
            assertThatThrownBy(() -> pedidos.finalizar(empresa, cliente, novo))
                    .isInstanceOf(IllegalStateException.class).hasMessage("falha ao abrir o chamado");

            assertThat(pedidosNoBancoNaFalha).hasValue(1);
            assertThat(enderecosNoBancoNaFalha).hasValue(1);
            assertThat(contar("pedido", cliente)).isZero();
            assertThat(enderecosDoCliente(cliente)).isZero();
            assertThat(contar("conversa", cliente)).isZero();
        } finally {
            carrinho.remover(empresa, cliente, variante, null);
            jdbc.update("DELETE FROM carrinho WHERE cliente_id = ?", cliente);
            jdbc.update("DELETE FROM cliente WHERE id = ?", cliente);
        }
    }
}
