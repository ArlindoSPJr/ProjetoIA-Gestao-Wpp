package app.gestaoIAWpp.conversa;

import static app.gestaoIAWpp.conversa.BancoDeConversa.DOCUMENTO_OUTRA_EMPRESA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import app.gestaoIAWpp.cliente.ClienteService;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

@DataJpaTest
@AutoConfigureTestDatabase(replace = NONE)
@Import({TestcontainersConfiguration.class, ConversaService.class, ClienteService.class})
@RecordApplicationEvents
class ConversaServiceIT {

    @Autowired
    ConversaService service;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @Autowired
    ApplicationEvents eventos;

    private BancoDeConversa banco;

    @BeforeEach
    void montarBanco() {
        banco = new BancoDeConversa(jdbc);
    }

    @Test
    @DisplayName("T25 cria a conversa uma vez e grava mensagens e data da última mensagem do cliente")
    void deveCriarConversaUmaVez_eGravarMensagemEData_quandoPrimeiraMensagem() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = banco.cliente(empresa);

        service.registrarMensagemDoCliente(empresa, cliente, "oi");
        EstadoConversa estado = service.registrarMensagemDoCliente(empresa, cliente, "tem camisa?");
        em.flush();

        assertThat(estado).isEqualTo(EstadoConversa.BOT);
        assertThat(jdbc.queryForList("SELECT estado FROM conversa WHERE cliente_id = ?", String.class, cliente))
                .containsExactly("BOT");
        assertThat(jdbc.queryForList("""
                SELECT m.autor FROM mensagem_conversa m JOIN conversa c ON c.id = m.conversa_id
                WHERE c.cliente_id = ?
                """, String.class, cliente)).containsExactly("CLIENTE", "CLIENTE");
        assertThat(jdbc.queryForObject(
                "SELECT ultima_mensagem_cliente_em IS NOT NULL FROM conversa WHERE cliente_id = ?", Boolean.class,
                cliente)).isTrue();
    }

    private void recuarChamado(UUID empresa, UUID cliente, int minutos) {
        jdbc.update("""
                UPDATE chamado SET criado_em = now() - make_interval(mins => ?)
                WHERE conversa_id = (SELECT id FROM conversa WHERE empresa_id = ? AND cliente_id = ?)
                """, minutos, empresa, cliente);
    }

    private Instant criadoEmNoBanco(UUID chamado) {
        return jdbc.queryForObject("SELECT criado_em FROM chamado WHERE id = ?", OffsetDateTime.class, chamado)
                .toInstant();
    }

    private int contar(String sql, UUID empresa) {
        return jdbc.queryForObject(sql, Integer.class, empresa);
    }

    @Test
    @DisplayName("T27 chamadosAbertos devolve só os abertos da empresa, por data, com cliente, motivos e pedido")
    void deveDevolverSoOsChamadosAbertosDaEmpresa_comMotivosEPedido() {
        UUID empresaA = banco.lojaDemo();
        UUID empresaB = banco.empresa(DOCUMENTO_OUTRA_EMPRESA);
        UUID comDoisMotivos = banco.cliente(empresaA);
        UUID comPedido = banco.cliente(empresaA);
        UUID atendido = banco.cliente(empresaA);
        UUID daOutra = banco.cliente(empresaB);
        UUID pedido = banco.pedido(empresaA, comPedido);
        service.chamarAtendente(empresaA, comDoisMotivos, MotivoChamado.CLIENTE_PEDIU, null);
        service.chamarAtendente(empresaA, comDoisMotivos, MotivoChamado.FALHA_TECNICA, null);
        service.chamarAtendente(empresaA, comPedido, MotivoChamado.PEDIDO_FINALIZADO, pedido);
        service.chamarAtendente(empresaA, atendido, MotivoChamado.CLIENTE_PEDIU, null);
        service.chamarAtendente(empresaB, daOutra, MotivoChamado.CLIENTE_PEDIU, null);
        em.flush();
        jdbc.update("""
                UPDATE chamado SET status = 'ATENDIDO'
                WHERE conversa_id = (SELECT id FROM conversa WHERE cliente_id = ?)
                """, atendido);
        // Dentro da transação do teste now() é o mesmo para todos: separa as datas para provar a ordenação.
        recuarChamado(empresaA, comDoisMotivos, 1);
        recuarChamado(empresaA, comPedido, 2);
        em.clear();

        List<ChamadoResumo> abertos = service.chamadosAbertos(empresaA);

        assertThat(abertos).extracting(ChamadoResumo::clienteId).containsExactly(comPedido, comDoisMotivos);
        assertThat(abertos.get(0).pedidoId()).isEqualTo(pedido);
        assertThat(abertos.get(0).motivos()).containsExactly(MotivoChamado.PEDIDO_FINALIZADO);
        assertThat(abertos.get(1).pedidoId()).isNull();
        assertThat(abertos.get(1).motivos()).containsExactly(MotivoChamado.CLIENTE_PEDIU,
                MotivoChamado.FALHA_TECNICA);
        assertThat(abertos.get(0).criadoEm().toInstant()).isEqualTo(criadoEmNoBanco(abertos.get(0).id()));
        assertThat(abertos.get(1).criadoEm().toInstant()).isEqualTo(criadoEmNoBanco(abertos.get(1).id()));
        assertThat(abertos.get(0).criadoEm()).isBefore(abertos.get(1).criadoEm());
    }

    @Test
    @DisplayName("T44 reiniciarDemo apaga conversas, mensagens, chamados e motivos só da empresa")
    void deveApagarSoDaEmpresa_quandoReiniciarDemo() {
        UUID empresaA = banco.lojaDemo();
        UUID empresaB = banco.empresa(DOCUMENTO_OUTRA_EMPRESA);
        UUID clienteA = banco.cliente(empresaA);
        UUID clienteB = banco.cliente(empresaB);
        for (UUID[] par : List.of(new UUID[] {empresaA, clienteA}, new UUID[] {empresaB, clienteB})) {
            service.registrarMensagemDoCliente(par[0], par[1], "oi");
            service.registrarRespostaDoBot(par[0], par[1], "olá");
            service.chamarAtendente(par[0], par[1], MotivoChamado.CLIENTE_PEDIU, null);
            service.chamarAtendente(par[0], par[1], MotivoChamado.FALHA_TECNICA, null);
        }
        em.flush();
        assertThat(contagens(empresaA)).containsExactly(1, 2, 1, 2);

        service.reiniciarDemo(empresaA);

        assertThat(contagens(empresaA)).containsExactly(0, 0, 0, 0);
        assertThat(contagens(empresaB)).containsExactly(1, 2, 1, 2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM chamado_motivo", Integer.class)).isEqualTo(2);
    }

    /** Linhas da empresa em conversa, mensagem_conversa, chamado e chamado_motivo (nesta ordem). */
    private List<Integer> contagens(UUID empresa) {
        return List.of(
                contar("SELECT count(*) FROM conversa WHERE empresa_id = ?", empresa),
                contar("""
                        SELECT count(*) FROM mensagem_conversa m JOIN conversa c ON c.id = m.conversa_id
                        WHERE c.empresa_id = ?
                        """, empresa),
                contar("SELECT count(*) FROM chamado WHERE empresa_id = ?", empresa),
                contar("""
                        SELECT count(*) FROM chamado_motivo m JOIN chamado c ON c.id = m.chamado_id
                        WHERE c.empresa_id = ?
                        """, empresa));
    }

    private List<EventoAtendimento> eventosDeAssumir() {
        return eventos.stream(EventoAtendimento.class)
                .filter(e -> e.tipo() == TipoEventoAtendimento.CONVERSA_ASSUMIDA).toList();
    }

    private String estadoDaConversa(UUID conversa) {
        return jdbc.queryForObject("SELECT estado FROM conversa WHERE id = ?", String.class, conversa);
    }

    @Test
    @DisplayName("T08 assumir leva a conversa a HUMANO e o chamado aberto a ATENDIDO e publica o evento com o chamado")
    void deveAssumirComUpdateReturning_quandoConversaAguardaComChamadoAberto() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = banco.cliente(empresa);
        UUID conversa = banco.conversa(empresa, cliente, "AGUARDANDO_HUMANO", null);
        UUID chamado = banco.chamado(empresa, conversa, null, "ABERTO");

        service.assumir(empresa, conversa);

        assertThat(estadoDaConversa(conversa)).isEqualTo("HUMANO");
        assertThat(jdbc.queryForObject("SELECT status FROM chamado WHERE id = ?", String.class, chamado))
                .isEqualTo("ATENDIDO");
        assertThat(eventosDeAssumir()).containsExactly(
                new EventoAtendimento(TipoEventoAtendimento.CONVERSA_ASSUMIDA, empresa, cliente, chamado));
    }

    @Test
    @DisplayName("T09 assumir sem chamado aberto leva a conversa a HUMANO e publica o evento com o chamado nulo")
    void deveAssumirSemChamadoNoEvento_quandoNaoHaChamadoAberto() {
        UUID empresa = banco.lojaDemo();
        UUID cliente = banco.cliente(empresa);
        UUID conversa = banco.conversa(empresa, cliente, "AGUARDANDO_HUMANO", null);
        UUID atendido = banco.chamado(empresa, conversa, null, "ATENDIDO");

        service.assumir(empresa, conversa);

        assertThat(estadoDaConversa(conversa)).isEqualTo("HUMANO");
        assertThat(jdbc.queryForObject("SELECT status FROM chamado WHERE id = ?", String.class, atendido))
                .isEqualTo("ATENDIDO");
        assertThat(eventosDeAssumir()).containsExactly(
                new EventoAtendimento(TipoEventoAtendimento.CONVERSA_ASSUMIDA, empresa, cliente, null));
    }

    @Test
    @DisplayName("T10 assumir conversa que já está em HUMANO lança NaoAguardaAtendente, sem mudar o chamado nem publicar")
    void deveLancarNaoAguardaAtendente_quandoConversaJaEstaEmHumano() {
        UUID empresa = banco.lojaDemo();
        UUID conversa = banco.conversa(empresa, banco.cliente(empresa), "HUMANO", null);
        UUID chamado = banco.chamado(empresa, conversa, null, "ABERTO");

        assertThatThrownBy(() -> service.assumir(empresa, conversa))
                .isInstanceOf(ConversaNaoAguardaAtendenteException.class);

        assertThat(jdbc.queryForObject("SELECT status FROM chamado WHERE id = ?", String.class, chamado))
                .isEqualTo("ABERTO");
        assertThat(eventosDeAssumir()).isEmpty();
    }

    @Test
    @DisplayName("T11 assumir conversa de outra empresa lança NaoEncontrada, sem mudar a conversa nem publicar")
    void deveLancarNaoEncontrada_quandoConversaEhDeOutraEmpresa() {
        UUID empresa = banco.lojaDemo();
        UUID outra = banco.empresa(DOCUMENTO_OUTRA_EMPRESA);
        UUID conversaDaOutra = banco.conversa(outra, banco.cliente(outra), "AGUARDANDO_HUMANO", null);

        assertThatThrownBy(() -> service.assumir(empresa, conversaDaOutra))
                .isInstanceOf(ConversaNaoEncontradaException.class);

        assertThat(estadoDaConversa(conversaDaOutra)).isEqualTo("AGUARDANDO_HUMANO");
        assertThat(eventosDeAssumir()).isEmpty();
    }
}
