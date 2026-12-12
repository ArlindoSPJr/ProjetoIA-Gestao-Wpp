package app.gestaoIAWpp.conversa;

import static app.gestaoIAWpp.conversa.BancoDeConversa.DOCUMENTO_LOJA_DEMO;
import static app.gestaoIAWpp.conversa.BancoDeConversa.DOCUMENTO_OUTRA_EMPRESA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace.NONE;

import app.gestaoIAWpp.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = NONE)
@Import(TestcontainersConfiguration.class)
class ConversaSchemaIT {

    /** Qual referência da conversa ou do chamado vem da outra empresa. */
    enum ReferenciaDeOutraEmpresa {
        CLIENTE_DA_CONVERSA("fk_conversa_cliente_empresa"),
        CONVERSA_DO_CHAMADO("fk_chamado_conversa_empresa"),
        PEDIDO_DO_CHAMADO("fk_chamado_pedido_empresa");

        private final String constraint;

        ReferenciaDeOutraEmpresa(String constraint) {
            this.constraint = constraint;
        }
    }

    /** Uma empresa com um cliente e a conversa dele. */
    private record Dono(UUID empresa, UUID cliente, UUID conversa) {
    }

    @Autowired
    JdbcTemplate jdbc;

    private BancoDeConversa banco;

    @BeforeEach
    void montarBanco() {
        banco = new BancoDeConversa(jdbc);
    }

    private Dono dono(String documento) {
        UUID empresa = banco.empresa(documento);
        UUID cliente = banco.cliente(empresa);
        return new Dono(empresa, cliente, banco.conversa(empresa, cliente));
    }

    private int contar(String tabela) {
        return jdbc.queryForObject("SELECT count(*) FROM " + tabela, Integer.class);
    }

    @Test
    @DisplayName("deve aceitar conversa e chamado com todas as referências da mesma empresa")
    void deveAceitarConversaEChamado_quandoReferenciasSaoDaMesmaEmpresa() {
        Dono a = dono(DOCUMENTO_LOJA_DEMO);

        assertThatCode(() -> {
            banco.chamado(a.empresa(), a.conversa(), null, "ATENDIDO");
            banco.chamado(a.empresa(), a.conversa(), banco.pedido(a.empresa(), a.cliente()), "ABERTO");
        }).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "T51 recusa {0} de outra empresa")
    @EnumSource(ReferenciaDeOutraEmpresa.class)
    void deveRecusarReferencia_quandoEDeOutraEmpresa(ReferenciaDeOutraEmpresa intrusa) {
        Dono a = dono(DOCUMENTO_LOJA_DEMO);
        Dono b = dono(DOCUMENTO_OUTRA_EMPRESA);

        assertThatThrownBy(() -> {
            switch (intrusa) {
                // cliente sem conversa: assim só a FK composta pode recusar, não o índice único parcial
                case CLIENTE_DA_CONVERSA -> banco.conversa(a.empresa(), banco.cliente(b.empresa()));
                case CONVERSA_DO_CHAMADO -> banco.chamado(a.empresa(), b.conversa(), null, "ABERTO");
                case PEDIDO_DO_CHAMADO ->
                        banco.chamado(a.empresa(), a.conversa(), banco.pedido(b.empresa(), b.cliente()), "ABERTO");
            }
        }).isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining(intrusa.constraint);
    }

    @Test
    @DisplayName("T48 recusa segundo chamado aberto na mesma conversa")
    void deveRecusarSegundoChamadoAberto_quandoConversaJaTemUmAberto() {
        Dono a = dono(DOCUMENTO_LOJA_DEMO);
        banco.chamado(a.empresa(), a.conversa(), null, "ABERTO");

        assertThatThrownBy(() -> banco.chamado(a.empresa(), a.conversa(), null, "ABERTO"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("T48 aceita novo chamado aberto depois que o anterior foi atendido")
    void deveAceitarOutroChamadoAberto_quandoOAnteriorFoiAtendido() {
        Dono a = dono(DOCUMENTO_LOJA_DEMO);
        banco.chamado(a.empresa(), a.conversa(), null, "ATENDIDO");

        assertThatCode(() -> banco.chamado(a.empresa(), a.conversa(), null, "ABERTO")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("deve apagar mensagens, chamados e motivos quando a conversa é apagada")
    void deveApagarMensagensEChamados_quandoConversaApagada() {
        Dono a = dono(DOCUMENTO_LOJA_DEMO);
        jdbc.update("INSERT INTO mensagem_conversa (conversa_id, autor, texto) VALUES (?, 'CLIENTE', 'oi')",
                a.conversa());
        UUID chamado = banco.chamado(a.empresa(), a.conversa(), null, "ABERTO");
        jdbc.update("INSERT INTO chamado_motivo (chamado_id, ordem, motivo) VALUES (?, 0, 'CLIENTE_PEDIU')", chamado);

        jdbc.update("DELETE FROM conversa WHERE id = ?", a.conversa());

        assertThat(contar("mensagem_conversa")).isZero();
        assertThat(contar("chamado")).isZero();
        assertThat(contar("chamado_motivo")).isZero();
    }
}
