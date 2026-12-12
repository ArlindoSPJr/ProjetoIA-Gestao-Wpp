package app.gestaoIAWpp.conversa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.RecordApplicationEvents;

@DataJpaTest
@AutoConfigureTestDatabase(replace = NONE)
@RecordApplicationEvents
@Import({TestcontainersConfiguration.class, ConversaService.class})
class ConversaServiceIT {

    @Autowired
    ConversaService service;

    @Autowired
    ConversaRepository conversas;

    @Autowired
    ChamadoRepository chamados;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    private UUID lojaDemo() {
        return jdbc.queryForObject("SELECT id FROM empresa WHERE documento = '11222333000181'", UUID.class);
    }

    private UUID novoCliente(UUID empresa) {
        return jdbc.queryForObject("INSERT INTO cliente (empresa_id, user_id) VALUES (?, ?) RETURNING id",
                UUID.class, empresa, "u-" + UUID.randomUUID());
    }

    @Test
    @DisplayName("T25 cria a conversa uma vez e grava mensagens e data da última mensagem do cliente")
    void deveCriarConversaUmaVez_eGravarMensagemEData_quandoPrimeiraMensagem() {
        UUID empresa = lojaDemo();
        UUID cliente = novoCliente(empresa);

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

    @Test
    @DisplayName("Mapeamento de Chamado, motivos e consultas dos repositórios contra o schema")
    void deveMapearChamadoEConsultas_quandoPersistidoContraOSchema() {
        UUID empresa = lojaDemo();
        UUID cliente = novoCliente(empresa);
        service.registrarMensagemDoCliente(empresa, cliente, "oi");
        UUID conversa = conversas.findByEmpresaIdAndClienteIdAndEstadoNot(empresa, cliente, EstadoConversa.ENCERRADA)
                .orElseThrow().getId();
        Chamado chamado = new Chamado(conversa, empresa, null, MotivoChamado.CLIENTE_PEDIU);
        chamado.acrescentar(MotivoChamado.FALHA_TECNICA, null);
        chamados.save(chamado);
        em.flush();
        em.clear();

        Chamado lido = chamados.findByConversaIdAndEmpresaIdAndStatus(conversa, empresa, StatusChamado.ABERTO)
                .orElseThrow();

        assertThat(lido.getMotivos()).containsExactly(MotivoChamado.CLIENTE_PEDIU, MotivoChamado.FALHA_TECNICA);
        assertThat(lido.getCriadoEm()).isNotNull();
        assertThat(chamados.findByEmpresaIdAndStatusOrderByCriadoEmAsc(empresa, StatusChamado.ABERTO))
                .extracting(Chamado::getId).contains(lido.getId());
        assertThat(conversas.findByEmpresaIdAndIdIn(empresa, List.of(conversa))).hasSize(1);
        assertThat(conversas.apagarDaEmpresa(empresa)).isPositive();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM chamado WHERE conversa_id = ?", Integer.class, conversa))
                .isZero();
    }
}
