package app.gestaoIAWpp.conversa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.pedido.PedidoFinalizado;
import java.time.OffsetDateTime;
import java.util.List;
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
    private static final UUID PEDIDO = UUID.randomUUID();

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

    private Chamado chamadoAberto(UUID pedidoId) {
        Chamado chamado = new Chamado(CONVERSA, EMPRESA, pedidoId, MotivoChamado.CLIENTE_PEDIU);
        ReflectionTestUtils.setField(chamado, "id", CHAMADO);
        when(chamados.findByConversaIdAndEmpresaIdAndStatus(CONVERSA, EMPRESA, StatusChamado.ABERTO))
                .thenReturn(Optional.of(chamado));
        return chamado;
    }

    @Test
    @DisplayName("T20 sem chamado aberto cria o chamado, move a conversa para AGUARDANDO_HUMANO e publica CHAMADO_ABERTO")
    void deveCriarChamadoEPublicarChamadoAberto_quandoNaoHaChamadoAberto() {
        Conversa conversa = conversaExistente();
        when(chamados.findByConversaIdAndEmpresaIdAndStatus(CONVERSA, EMPRESA, StatusChamado.ABERTO))
                .thenReturn(Optional.empty());
        when(chamados.save(any(Chamado.class))).thenAnswer(i -> {
            Chamado salvo = i.getArgument(0);
            ReflectionTestUtils.setField(salvo, "id", CHAMADO);
            return salvo;
        });

        service.chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.CLIENTE_PEDIU, PEDIDO);

        assertThat(conversa.getEstado()).isEqualTo(EstadoConversa.AGUARDANDO_HUMANO);
        ArgumentCaptor<Chamado> salvo = ArgumentCaptor.forClass(Chamado.class);
        verify(chamados).save(salvo.capture());
        assertThat(salvo.getValue().getMotivos()).containsExactly(MotivoChamado.CLIENTE_PEDIU);
        assertThat(salvo.getValue().getPedidoId()).isEqualTo(PEDIDO);
        assertThat(salvo.getValue().getConversaId()).isEqualTo(CONVERSA);
        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ABERTO, EMPRESA, CLIENTE, CHAMADO));
    }

    @Test
    @DisplayName("T21 com chamado aberto acrescenta o motivo ao mesmo chamado e publica CHAMADO_ATUALIZADO")
    void deveAcrescentarMotivoEPublicarChamadoAtualizado_quandoJaHaChamadoAberto() {
        conversaExistente();
        Chamado existente = chamadoAberto(null);

        service.chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.FALHA_TECNICA, null);

        assertThat(existente.getMotivos()).containsExactly(MotivoChamado.CLIENTE_PEDIU, MotivoChamado.FALHA_TECNICA);
        verify(chamados, never()).save(any(Chamado.class));
        verify(eventos).publishEvent(
                new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ATUALIZADO, EMPRESA, CLIENTE, CHAMADO));
    }

    @Test
    @DisplayName("Chamado aberto sem pedido passa a guardar o pedido que chega com o novo motivo")
    void deveGuardarOPedido_quandoChamadoAbertoRecebePedidoId() {
        conversaExistente();
        Chamado existente = chamadoAberto(null);

        service.chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.PEDIDO_FINALIZADO, PEDIDO);

        assertThat(existente.getPedidoId()).isEqualTo(PEDIDO);
    }

    @Test
    @DisplayName("Chamado aberto com pedido mantém o pedido quando o novo motivo vem sem pedido")
    void deveManterOPedido_quandoNovoMotivoVemSemPedidoId() {
        conversaExistente();
        Chamado existente = chamadoAberto(PEDIDO);

        service.chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.FALHA_TECNICA, null);

        assertThat(existente.getPedidoId()).isEqualTo(PEDIDO);
    }

    @Test
    @DisplayName("T22 pedido finalizado chama o atendente com o motivo PEDIDO_FINALIZADO e o pedido do evento")
    void deveChamarAtendenteComPedidoFinalizado_quandoPedidoFinalizado() {
        conversaExistente();
        when(chamados.findByConversaIdAndEmpresaIdAndStatus(CONVERSA, EMPRESA, StatusChamado.ABERTO))
                .thenReturn(Optional.empty());
        when(chamados.save(any(Chamado.class))).thenAnswer(i -> i.getArgument(0));

        service.aoFinalizarPedido(new PedidoFinalizado(PEDIDO, EMPRESA, CLIENTE));

        ArgumentCaptor<Chamado> salvo = ArgumentCaptor.forClass(Chamado.class);
        verify(chamados).save(salvo.capture());
        assertThat(salvo.getValue().getMotivos()).containsExactly(MotivoChamado.PEDIDO_FINALIZADO);
        assertThat(salvo.getValue().getPedidoId()).isEqualTo(PEDIDO);
    }

    @Test
    @DisplayName("Chamados abertos saem em ordem de data, com o cliente da conversa e motivos imutáveis")
    void deveDevolverResumosComClienteDaConversa_quandoHaChamadosAbertos() {
        Chamado chamado = new Chamado(CONVERSA, EMPRESA, PEDIDO, MotivoChamado.PEDIDO_FINALIZADO);
        ReflectionTestUtils.setField(chamado, "id", CHAMADO);
        when(chamados.findByEmpresaIdAndStatusOrderByCriadoEmAsc(EMPRESA, StatusChamado.ABERTO))
                .thenReturn(List.of(chamado));
        Conversa conversa = new Conversa(EMPRESA, CLIENTE);
        ReflectionTestUtils.setField(conversa, "id", CONVERSA);
        when(conversas.findByEmpresaIdAndIdIn(EMPRESA, List.of(CONVERSA))).thenReturn(List.of(conversa));

        List<ChamadoResumo> resumos = service.chamadosAbertos(EMPRESA);

        assertThat(resumos).containsExactly(new ChamadoResumo(CHAMADO, CONVERSA, CLIENTE, PEDIDO,
                List.of(MotivoChamado.PEDIDO_FINALIZADO), null));
        assertThatThrownBy(() -> resumos.get(0).motivos().add(MotivoChamado.FALHA_TECNICA))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("Sem chamados abertos devolve lista vazia sem consultar as conversas")
    void deveDevolverListaVazia_quandoNaoHaChamadosAbertos() {
        when(chamados.findByEmpresaIdAndStatusOrderByCriadoEmAsc(EMPRESA, StatusChamado.ABERTO))
                .thenReturn(List.of());

        assertThat(service.chamadosAbertos(EMPRESA)).isEmpty();
        verifyNoInteractions(conversas);
    }

    @Test
    @DisplayName("Reiniciar a demo apaga as conversas da empresa")
    void deveApagarConversasDaEmpresa_quandoReiniciarDemo() {
        service.reiniciarDemo(EMPRESA);

        verify(conversas).apagarDaEmpresa(EMPRESA);
    }
}
