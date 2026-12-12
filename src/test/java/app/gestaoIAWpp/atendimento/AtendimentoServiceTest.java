package app.gestaoIAWpp.atendimento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.ai.AgenteAtendimento;
import app.gestaoIAWpp.ai.AgenteResponse;
import app.gestaoIAWpp.cliente.ClienteResumo;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.conversa.ConversaService;
import app.gestaoIAWpp.conversa.EstadoConversa;
import app.gestaoIAWpp.conversa.MotivoChamado;
import app.gestaoIAWpp.empresa.NumeroNaoCadastradoException;
import app.gestaoIAWpp.empresa.NumeroWhatsappService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;

class AtendimentoServiceTest {

    private static final UUID EMPRESA = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();
    private static final String NUMERO = "simulador-loja-demo";
    private static final String USER_ID = "BR.SIM5511999990000";

    private final NumeroWhatsappService numeros = mock(NumeroWhatsappService.class);
    private final ClienteService clientes = mock(ClienteService.class);
    private final ConversaService conversas = mock(ConversaService.class);
    private final AgenteAtendimento agente = mock(AgenteAtendimento.class);
    private final AtendimentoService service = new AtendimentoService(numeros, clientes, conversas, agente);

    private void numeroAtivo() {
        when(numeros.empresaDoNumero(NUMERO)).thenReturn(EMPRESA);
    }

    private void clienteComConversa(EstadoConversa estado, String textoGravado) {
        numeroAtivo();
        when(clientes.identificar(EMPRESA, USER_ID, "5511999990000"))
                .thenReturn(new ClienteResumo(CLIENTE, USER_ID, "5511999990000"));
        when(conversas.registrarMensagemDoCliente(EMPRESA, CLIENTE, textoGravado)).thenReturn(estado);
    }

    @Test
    @DisplayName("T22 recusa sem chamar o agente quando o número não existe ou está inativo")
    void deveRecusarSemChamarAgente_quandoNumeroNaoCadastradoOuInativo() {
        when(numeros.empresaDoNumero(NUMERO)).thenThrow(new NumeroNaoCadastradoException());

        assertThrows(NumeroNaoCadastradoException.class,
                () -> service.processarMensagem(NUMERO, USER_ID, "5511999990000", "oi"));

        verifyNoInteractions(agente, clientes);
    }

    @Test
    @DisplayName("T23 identifica o cliente e passa os ids ao agente")
    void deveIdentificarClienteEPassarIdsAoAgente_quandoNumeroValido() {
        numeroAtivo();
        ClienteResumo cliente = new ClienteResumo(CLIENTE, USER_ID, "5511999990000");
        when(clientes.identificar(EMPRESA, USER_ID, "5511999990000")).thenReturn(cliente);
        when(conversas.registrarMensagemDoCliente(EMPRESA, CLIENTE, "oi")).thenReturn(EstadoConversa.BOT);
        when(agente.responder(EMPRESA, CLIENTE, "oi")).thenReturn(new AgenteResponse("olá", List.of(), false));

        AgenteResponse r = service.processarMensagem(NUMERO, USER_ID, "5511999990000", "  oi ");

        assertThat(r.texto()).isEqualTo("olá");
        verify(agente).responder(EMPRESA, CLIENTE, "oi");
    }

    @Test
    void deveAceitarTelefoneNulo_quandoCanalNaoInformaTelefone() {
        numeroAtivo();
        ClienteResumo cliente = new ClienteResumo(CLIENTE, USER_ID, null);
        when(clientes.identificar(EMPRESA, USER_ID, null)).thenReturn(cliente);
        when(conversas.registrarMensagemDoCliente(EMPRESA, CLIENTE, "oi")).thenReturn(EstadoConversa.BOT);
        when(agente.responder(EMPRESA, CLIENTE, "oi")).thenReturn(new AgenteResponse("olá", List.of(), false));

        assertThat(service.processarMensagem(NUMERO, USER_ID, null, "oi").texto()).isEqualTo("olá");
    }

    @Test
    void deveLancarSemConsultarRepositorio_quandoUserIdOuTextoEmBranco() {
        var e1 = assertThrows(IllegalArgumentException.class,
                () -> service.processarMensagem(NUMERO, USER_ID, null, " "));
        assertThrows(IllegalArgumentException.class, () -> service.processarMensagem(NUMERO, null, null, "oi"));
        assertThrows(IllegalArgumentException.class, () -> service.processarMensagem(NUMERO, " ", null, "oi"));
        assertThrows(IllegalArgumentException.class, () -> service.processarMensagem(NUMERO, USER_ID, null, null));

        assertThat(e1).hasMessage("Telefone e texto são obrigatórios.");
        verifyNoInteractions(numeros, clientes, conversas, agente);
    }

    @Test
    @DisplayName("T28 responde a mensagem fixa sem chamar o agente quando a conversa aguarda humano")
    void deveResponderMensagemFixaSemChamarAgente_quandoConversaAguardaHumano() {
        clienteComConversa(EstadoConversa.AGUARDANDO_HUMANO, "preciso de ajuda");

        AgenteResponse r = service.processarMensagem(NUMERO, USER_ID, "5511999990000", " preciso de ajuda ");

        assertThat(r.texto()).isEqualTo(AtendimentoService.MENSAGEM_AGUARDANDO_ATENDENTE);
        assertThat(r.iteracoes()).isEmpty();
        assertThat(r.fallback()).isFalse();
        verifyNoInteractions(agente);
        verify(conversas).registrarRespostaDoBot(EMPRESA, CLIENTE, AtendimentoService.MENSAGEM_AGUARDANDO_ATENDENTE);
    }

    @ParameterizedTest
    @EnumSource(names = {"HUMANO", "ENCERRADA"})
    void deveResponderMensagemFixa_quandoConversaEstaEmOutroEstadoQueNaoBot(EstadoConversa estado) {
        clienteComConversa(estado, "oi");

        AgenteResponse r = service.processarMensagem(NUMERO, USER_ID, "5511999990000", "oi");

        assertThat(r.texto()).isEqualTo(AtendimentoService.MENSAGEM_AGUARDANDO_ATENDENTE);
        verifyNoInteractions(agente);
    }

    @Test
    @DisplayName("T29 grava a resposta do agente sem chamar atendente no turno normal")
    void deveGravarRespostaDoAgenteSemChamarAtendente_quandoTurnoNormal() {
        clienteComConversa(EstadoConversa.BOT, "oi");
        when(agente.responder(EMPRESA, CLIENTE, "oi")).thenReturn(new AgenteResponse("olá", List.of(), false));

        AgenteResponse r = service.processarMensagem(NUMERO, USER_ID, "5511999990000", "  oi ");

        assertThat(r.texto()).isEqualTo("olá");
        verify(conversas).registrarMensagemDoCliente(EMPRESA, CLIENTE, "oi");
        verify(conversas).registrarRespostaDoBot(EMPRESA, CLIENTE, "olá");
        verify(conversas, never()).chamarAtendente(any(), any(), any(), any());
    }

    @Test
    @DisplayName("T30 chama o atendente e depois grava a resposta quando o turno cai no fallback")
    void deveChamarAtendenteEGravarResposta_quandoTurnoCaiNoFallback() {
        clienteComConversa(EstadoConversa.BOT, "oi");
        when(agente.responder(EMPRESA, CLIENTE, "oi")).thenReturn(new AgenteResponse("vou chamar um atendente", List.of(), true));

        AgenteResponse r = service.processarMensagem(NUMERO, USER_ID, "5511999990000", "oi");

        assertThat(r.texto()).isEqualTo("vou chamar um atendente");
        InOrder ordem = inOrder(conversas);
        ordem.verify(conversas).chamarAtendente(EMPRESA, CLIENTE, MotivoChamado.FALHA_TECNICA, null);
        ordem.verify(conversas).registrarRespostaDoBot(EMPRESA, CLIENTE, "vou chamar um atendente");
    }
}
