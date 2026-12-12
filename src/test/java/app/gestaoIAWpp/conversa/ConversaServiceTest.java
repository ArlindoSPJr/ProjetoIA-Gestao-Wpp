package app.gestaoIAWpp.conversa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ConversaServiceTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();
    private static final UUID CONVERSA = UUID.randomUUID();
    private static final UUID CHAMADO = UUID.randomUUID();

    @Mock
    ConversaRepository conversas;

    @Mock
    MensagemConversaRepository mensagens;

    @Mock
    ChamadoRepository chamados;

    @Mock
    ApplicationEventPublisher eventos;

    ConversaService service;

    @BeforeEach
    void montarServico() {
        service = new ConversaService(conversas, mensagens, chamados, eventos);
    }

    private Conversa conversaExistente() {
        Conversa conversa = new Conversa(EMPRESA, CLIENTE);
        ReflectionTestUtils.setField(conversa, "id", CONVERSA);
        when(conversas.findByEmpresaIdAndClienteIdAndEstadoNot(EMPRESA, CLIENTE, EstadoConversa.ENCERRADA))
                .thenReturn(Optional.of(conversa));
        return conversa;
    }

    @Test
    @DisplayName("T24 conversa em BOT recebe a mensagem e não publica evento")
    void deveRetornarBotSemEvento_quandoConversaEstaEmBot() {
        Conversa conversa = conversaExistente();
        OffsetDateTime antes = OffsetDateTime.now();

        EstadoConversa estado = service.registrarMensagemDoCliente(EMPRESA, CLIENTE, "oi");

        OffsetDateTime depois = OffsetDateTime.now();
        assertThat(estado).isEqualTo(EstadoConversa.BOT);
        ArgumentCaptor<MensagemConversa> mensagem = ArgumentCaptor.forClass(MensagemConversa.class);
        verify(mensagens).save(mensagem.capture());
        assertThat(mensagem.getValue()).extracting("conversaId", "autor", "texto")
                .containsExactly(CONVERSA, AutorMensagem.CLIENTE, "oi");
        assertThat(conversa.getUltimaMensagemClienteEm()).isBetween(antes, depois);
        verify(conversas).inserirSeNaoExiste(EMPRESA, CLIENTE);
        verifyNoInteractions(eventos);
        verifyNoInteractions(chamados);
    }

    @Test
    @DisplayName("T23 conversa aguardando humano grava a mensagem e publica NOVA_MENSAGEM com o chamado aberto")
    void deveRetornarAguardandoHumanoEPublicarNovaMensagem_quandoConversaAguardaHumano() {
        conversaExistente().aguardarHumano();
        Chamado chamado = new Chamado(CONVERSA, EMPRESA, null, MotivoChamado.CLIENTE_PEDIU);
        ReflectionTestUtils.setField(chamado, "id", CHAMADO);
        when(chamados.findByConversaIdAndEmpresaIdAndStatus(CONVERSA, EMPRESA, StatusChamado.ABERTO))
                .thenReturn(Optional.of(chamado));

        EstadoConversa estado = service.registrarMensagemDoCliente(EMPRESA, CLIENTE, "e agora?");

        assertThat(estado).isEqualTo(EstadoConversa.AGUARDANDO_HUMANO);
        verify(mensagens).save(any(MensagemConversa.class));
        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.NOVA_MENSAGEM, EMPRESA, CLIENTE, CHAMADO));
    }

    @Test
    @DisplayName("T26 resposta do bot é gravada com autor BOT e não mexe na data nem publica evento")
    void deveGravarMensagemComAutorBot_quandoRegistrarRespostaDoBot() {
        Conversa conversa = conversaExistente();

        service.registrarRespostaDoBot(EMPRESA, CLIENTE, "claro!");

        ArgumentCaptor<MensagemConversa> mensagem = ArgumentCaptor.forClass(MensagemConversa.class);
        verify(mensagens).save(mensagem.capture());
        assertThat(mensagem.getValue()).extracting("conversaId", "autor", "texto")
                .containsExactly(CONVERSA, AutorMensagem.BOT, "claro!");
        assertThat(conversa.getUltimaMensagemClienteEm()).isNull();
        verify(eventos, never()).publishEvent(any(Object.class));
    }
}
