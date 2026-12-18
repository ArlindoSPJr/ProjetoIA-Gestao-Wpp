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
import app.gestaoIAWpp.pedido.PedidoCancelado;
import app.gestaoIAWpp.pedido.PedidoResumo;
import app.gestaoIAWpp.pedido.PedidoService;
import app.gestaoIAWpp.produto.ProdutoService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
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

    private static final BigDecimal FRETE = new BigDecimal("10.00");

    /** Finaliza o pedido do cliente da Loja Demo e o atendente assume a conversa (HUMANO, chamado ATENDIDO). */
    private PedidoResumo pedidoAssumido(UUID empresa, UUID cliente) {
        PedidoResumo resumo = pedidos.finalizar(empresa, cliente, pedidoCompleto(empresa));
        UUID conversa = conversaDe(cliente);
        conversaService.assumir(empresa, conversa);
        return resumo;
    }

    private UUID conversaDe(UUID cliente) {
        return jdbc.queryForObject("SELECT id FROM conversa WHERE cliente_id = ?", UUID.class, cliente);
    }

    private String estadoDaConversa(UUID cliente) {
        return jdbc.queryForObject("SELECT estado FROM conversa WHERE cliente_id = ?", String.class, cliente);
    }

    private List<String> statusDosChamados(UUID cliente) {
        return jdbc.queryForList("""
                SELECT ch.status FROM chamado ch JOIN conversa c ON c.id = ch.conversa_id WHERE c.cliente_id = ?
                """, String.class, cliente);
    }

    private int estoqueDoCarrinhoDe(UUID cliente) {
        return jdbc.queryForObject("""
                SELECT v.quantidade_estoque FROM variante v JOIN item_carrinho i ON i.variante_id = v.id
                JOIN carrinho c ON c.id = i.carrinho_id WHERE c.cliente_id = ?
                """, Integer.class, cliente);
    }

    @Test
    @DisplayName("T46 cancelar devolve a conversa ao BOT, encerra o chamado, abandona o carrinho e devolve o estoque na mesma transação")
    void deveDevolverAoBotEncerrarChamadoEAbandonarCarrinho_quandoCancelaPedido() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        PedidoResumo resumo = pedidoAssumido(empresa, cliente);
        int estoqueReservado = estoqueDoCarrinhoDe(cliente);
        assertThat(estadoDaConversa(cliente)).isEqualTo("HUMANO");
        assertThat(statusDosChamados(cliente)).containsExactly("ATENDIDO");
        em.clear();

        pedidos.cancelar(empresa, resumo.id());
        em.flush();

        assertThat(jdbc.queryForObject("SELECT status FROM pedido WHERE id = ?", String.class, resumo.id()))
                .isEqualTo("CANCELADO");
        assertThat(estadoDaConversa(cliente)).isEqualTo("BOT");
        assertThat(statusDosChamados(cliente)).containsExactly("ENCERRADO");
        assertThat(jdbc.queryForObject("SELECT status FROM carrinho WHERE cliente_id = ?", String.class, cliente))
                .isEqualTo("ABANDONADO");
        assertThat(estoqueDoCarrinhoDe(cliente)).isEqualTo(estoqueReservado + 1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("T47 falha no listener do conversa desfaz o cancelamento inteiro: pedido, carrinho e estoque ficam como estavam")
    void deveDesfazerOCancelamento_quandoListenerDoConversaFalha() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        UUID pedido = pedidos.finalizar(empresa, cliente, pedidoCompleto(empresa)).id();
        int estoqueReservado = estoqueDoCarrinhoDe(cliente);
        List<Object> naFalha = new ArrayList<>();
        // Deixa o listener fazer o que faz e só então falha, depois de levar tudo ao banco: sem isso o antes e o
        // depois seriam iguais e a prova não provaria nada.
        doAnswer(invocacao -> {
            invocacao.callRealMethod();
            em.flush();
            naFalha.add(jdbc.queryForObject("SELECT status FROM pedido WHERE id = ?", String.class, pedido));
            naFalha.add(estoqueDoCarrinhoDe(cliente));
            throw new IllegalStateException("falha no listener");
        }).when(conversaService).aoCancelarPedido(any(PedidoCancelado.class));

        assertThatThrownBy(() -> pedidos.cancelar(empresa, pedido))
                .isInstanceOf(IllegalStateException.class).hasMessage("falha no listener");

        assertThat(naFalha).containsExactly("CANCELADO", estoqueReservado + 1);
        assertThat(jdbc.queryForObject("SELECT status FROM pedido WHERE id = ?", String.class, pedido))
                .isEqualTo("AGUARDANDO_VALIDACAO");
        assertThat(jdbc.queryForObject("SELECT status FROM carrinho WHERE cliente_id = ?", String.class, cliente))
                .isEqualTo("CONVERTIDO");
        assertThat(estoqueDoCarrinhoDe(cliente)).isEqualTo(estoqueReservado);
    }

    private List<EventoAtendimento> eventosDeAtendimento() {
        return eventos.stream(EventoAtendimento.class).toList();
    }

    @Test
    @DisplayName("T48 cancelar publica um CHAMADO_ENCERRADO com o chamado encerrado")
    void devePublicarUmChamadoEncerrado_quandoCancela() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        PedidoResumo resumo = pedidoAssumido(empresa, cliente);
        UUID chamado = jdbc.queryForObject("""
                SELECT ch.id FROM chamado ch JOIN conversa c ON c.id = ch.conversa_id WHERE c.cliente_id = ?
                """, UUID.class, cliente);
        eventos.clear();
        em.clear();

        pedidos.cancelar(empresa, resumo.id());

        assertThat(eventosDeAtendimento()).containsExactly(
                new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ENCERRADO, empresa, cliente, chamado));
    }

    @Test
    @DisplayName("T48 concluir publica um CHAMADO_ENCERRADO e validar não publica nenhum evento de atendimento")
    void devePublicarChamadoEncerradoSoNoConcluir_quandoValidaEDepoisConclui() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        PedidoResumo resumo = pedidoAssumido(empresa, cliente);
        eventos.clear();
        em.clear();

        pedidos.validar(empresa, resumo.id(), FRETE);

        assertThat(eventosDeAtendimento()).isEmpty();
        assertThat(estadoDaConversa(cliente)).isEqualTo("HUMANO");
        assertThat(statusDosChamados(cliente)).containsExactly("ATENDIDO");
        // Cada ação é uma requisição, com o seu contexto de persistência: limpa o do teste, que é um só.
        em.clear();

        pedidos.concluir(empresa, resumo.id());

        assertThat(eventosDeAtendimento()).singleElement()
                .satisfies(e -> assertThat(e.tipo()).isEqualTo(TipoEventoAtendimento.CHAMADO_ENCERRADO));
        assertThat(estadoDaConversa(cliente)).isEqualTo("BOT");
        assertThat(statusDosChamados(cliente)).containsExactly("ENCERRADO");
    }

    @Test
    @DisplayName("T49 depois de concluir, o detalhe da conversa ignora o chamado encerrado e um novo chamarAtendente abre outro")
    void deveIgnorarChamadoEncerradoEAbrirNovo_quandoChamaAtendenteDepoisDeConcluir() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        PedidoResumo resumo = pedidoAssumido(empresa, cliente);
        UUID conversa = conversaDe(cliente);
        em.clear();
        pedidos.validar(empresa, resumo.id(), FRETE);
        em.clear();
        pedidos.concluir(empresa, resumo.id());
        em.clear();

        ConversaDetalhe encerrado = conversaService.detalhe(empresa, conversa).orElseThrow();

        assertThat(encerrado.estado()).isEqualTo(EstadoConversa.BOT);
        assertThat(encerrado.pedidoId()).isNull();
        assertThat(encerrado.motivos()).isEmpty();
        assertThat(encerrado.chamadoCriadoEm()).isNull();

        conversaService.chamarAtendente(empresa, cliente, MotivoChamado.CLIENTE_PEDIU, null);
        em.flush();
        em.clear();

        ConversaDetalhe novo = conversaService.detalhe(empresa, conversa).orElseThrow();
        assertThat(novo.estado()).isEqualTo(EstadoConversa.AGUARDANDO_HUMANO);
        assertThat(novo.motivos()).containsExactly(MotivoChamado.CLIENTE_PEDIU);
        assertThat(statusDosChamados(cliente)).containsExactlyInAnyOrder("ENCERRADO", "ABERTO");
    }

    @Test
    @DisplayName("T46 cancelar antes de o atendente assumir: conversa AGUARDANDO_HUMANO volta ao BOT e o chamado ABERTO é encerrado")
    void deveDevolverAoBotEEncerrarChamadoAberto_quandoCancelaAntesDeAssumir() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        PedidoResumo resumo = pedidos.finalizar(empresa, cliente, pedidoCompleto(empresa));
        em.flush();
        assertThat(estadoDaConversa(cliente)).isEqualTo("AGUARDANDO_HUMANO");
        assertThat(statusDosChamados(cliente)).containsExactly("ABERTO");
        eventos.clear();
        em.clear();

        pedidos.cancelar(empresa, resumo.id());

        assertThat(estadoDaConversa(cliente)).isEqualTo("BOT");
        assertThat(statusDosChamados(cliente)).containsExactly("ENCERRADO");
        assertThat(eventosDeAtendimento()).singleElement()
                .satisfies(e -> assertThat(e.tipo()).isEqualTo(TipoEventoAtendimento.CHAMADO_ENCERRADO));
    }

    @Test
    @DisplayName("T26 conversa já em BOT e sem chamado aberto: concluir não muda nada e não publica evento")
    void naoDevePublicarEvento_quandoConversaJaEstaEmBotESemChamadoAberto() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = clienteComCarrinho(empresa);
        PedidoResumo resumo = pedidoAssumido(empresa, cliente);
        em.clear();
        pedidos.validar(empresa, resumo.id(), FRETE);
        em.clear();
        jdbc.update("UPDATE conversa SET estado = 'BOT' WHERE cliente_id = ?", cliente);
        jdbc.update("""
                UPDATE chamado SET status = 'ENCERRADO' WHERE conversa_id IN (SELECT id FROM conversa WHERE cliente_id = ?)
                """, cliente);
        eventos.clear();

        pedidos.concluir(empresa, resumo.id());

        assertThat(estadoDaConversa(cliente)).isEqualTo("BOT");
        assertThat(statusDosChamados(cliente)).containsExactly("ENCERRADO");
        assertThat(eventosDeAtendimento()).isEmpty();
    }
}
