package app.gestaoIAWpp.conversa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.pedido.Endereco;
import app.gestaoIAWpp.pedido.NovoPedido;
import app.gestaoIAWpp.pedido.PedidoResumo;
import app.gestaoIAWpp.pedido.PedidoService;
import app.gestaoIAWpp.produto.ProdutoService;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
@Import({TestcontainersConfiguration.class, ConversaService.class, ClienteService.class, PedidoService.class,
        CarrinhoService.class,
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

    private BancoDeConversa banco;

    /** Clientes que o teste criou: o único que o {@link #limparOQueOTesteCriou} apaga (com o que é deles). */
    private final List<UUID> clientesCriados = new ArrayList<>();

    @BeforeEach
    void montarBanco() {
        banco = new BancoDeConversa(jdbc);
    }

    /**
     * O T17 roda sem a transação do teste (o que ele grava é commitado ou revertido de verdade), então desfaz aqui, mesmo
     * que uma asserção falhe: devolve o estoque reservado no carrinho e apaga, por cliente, conversa (com mensagens e
     * chamados), pedido (com endereço), carrinho e o próprio cliente. No T16 a transação do teste desfaz tudo e isto é
     * inofensivo.
     */
    @AfterEach
    void limparOQueOTesteCriou() {
        for (UUID cliente : clientesCriados) {
            jdbc.update("DELETE FROM conversa WHERE cliente_id = ?", cliente);
            jdbc.update("DELETE FROM pedido WHERE cliente_id = ?", cliente);
            jdbc.update("""
                    UPDATE variante v SET quantidade_estoque = v.quantidade_estoque + i.quantidade
                    FROM item_carrinho i JOIN carrinho c ON c.id = i.carrinho_id
                    WHERE c.cliente_id = ? AND i.variante_id = v.id
                    """, cliente);
            jdbc.update("DELETE FROM carrinho WHERE cliente_id = ?", cliente);
            jdbc.update("DELETE FROM cliente WHERE id = ?", cliente);
        }
    }

    /** Cliente da Loja Demo com uma unidade da Camisa Básica de maior estoque no carrinho. */
    private UUID clienteComCarrinho(UUID empresa) {
        UUID cliente = banco.cliente(empresa);
        clientesCriados.add(cliente);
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

    private int contar(String sql, UUID cliente) {
        return jdbc.queryForObject(sql, Integer.class, cliente);
    }

    private int enderecosDoCliente(UUID cliente) {
        return contar("""
                SELECT count(*) FROM pedido_endereco e JOIN pedido p ON p.id = e.pedido_id WHERE p.cliente_id = ?
                """, cliente);
    }

    /** Quantas linhas do cliente existem em pedido, pedido_endereco, conversa e chamado. */
    private Map<String, Integer> linhasDoCliente(UUID cliente) {
        Map<String, Integer> linhas = new LinkedHashMap<>();
        linhas.put("pedido", contar("SELECT count(*) FROM pedido WHERE cliente_id = ?", cliente));
        linhas.put("pedido_endereco", enderecosDoCliente(cliente));
        linhas.put("conversa", contar("SELECT count(*) FROM conversa WHERE cliente_id = ?", cliente));
        linhas.put("chamado", contar("""
                SELECT count(*) FROM chamado ch JOIN conversa c ON c.id = ch.conversa_id WHERE c.cliente_id = ?
                """, cliente));
        return linhas;
    }

    @Test
    @DisplayName("T16 pedido completo grava pedido, endereço, chamado PEDIDO_FINALIZADO e conversa AGUARDANDO_HUMANO")
    void deveGravarPedidoEnderecoChamadoEConversa_quandoPedidoCompleto() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);

        PedidoResumo resumo = pedidos.finalizar(empresa, cliente, pedidoCompleto(empresa));
        em.flush();

        assertThat(jdbc.queryForObject("SELECT status FROM pedido WHERE id = ?", String.class, resumo.id()))
                .isEqualTo("AGUARDANDO_VALIDACAO");
        assertThat(enderecosDoCliente(cliente)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM carrinho WHERE cliente_id = ?", String.class, cliente))
                .isEqualTo("CONVERTIDO");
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
    @DisplayName("T17 falha ao abrir o chamado desfaz pedido, endereço, conversa e chamado já gravados (mesma transação)")
    void deveDesfazerTudo_quandoAberturaDoChamadoFalha() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        NovoPedido novo = pedidoCompleto(empresa);
        Map<String, Integer> naFalha = new LinkedHashMap<>();
        // Abre o chamado de verdade e só então falha, depois de levar tudo ao banco com o flush: sem isso o antes e o
        // depois seriam ambos vazios e a prova não provaria nada.
        doAnswer(invocacao -> {
            invocacao.callRealMethod();
            em.flush();
            naFalha.putAll(linhasDoCliente(cliente));
            throw new IllegalStateException("falha ao abrir o chamado");
        }).when(conversaService).chamarAtendente(any(), any(), any(), any());

        assertThatThrownBy(() -> pedidos.finalizar(empresa, cliente, novo))
                .isInstanceOf(IllegalStateException.class).hasMessage("falha ao abrir o chamado");

        assertThat(naFalha).isEqualTo(Map.of("pedido", 1, "pedido_endereco", 1, "conversa", 1, "chamado", 1));
        assertThat(linhasDoCliente(cliente))
                .isEqualTo(Map.of("pedido", 0, "pedido_endereco", 0, "conversa", 0, "chamado", 0));
    }
}
