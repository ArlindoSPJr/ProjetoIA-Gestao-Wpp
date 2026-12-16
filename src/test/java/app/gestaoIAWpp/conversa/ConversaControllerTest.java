package app.gestaoIAWpp.conversa;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@WebMvcTest(ConversaController.class)
class ConversaControllerTest {

    private static final Instant AGORA = Instant.parse("2026-12-16T12:00:00Z");

    @TestConfiguration
    static class RelogioFixo {
        @Bean
        Clock relogioFixo() {
            return Clock.fixed(AGORA, ZoneOffset.UTC);
        }
    }

    @Autowired MockMvc mvc;
    @MockitoBean ConversaService conversas;
    @MockitoBean CanalAtendimento canal;
    @MockitoBean EmpresaAtual empresaAtual;

    private final UUID empresa = UUID.randomUUID();

    @Test
    @DisplayName("GET de conversas pede o quadro da empresa atual com desde = agora - 24h e devolve o contrato JSON")
    void deveDevolverQuadroDaEmpresaAtual_quandoGetConversas() throws Exception {
        UUID conversaId = UUID.randomUUID();
        UUID clienteId = UUID.randomUUID();
        UUID pedidoId = UUID.randomUUID();
        when(empresaAtual.id()).thenReturn(empresa);
        var cartao = new ConversaNoQuadro(conversaId, EstadoConversa.AGUARDANDO_HUMANO, clienteId, "Ana",
                "5511999990000", new UltimaMensagem("oi", AutorMensagem.CLIENTE, OffsetDateTime.parse("2026-12-16T11:00:00Z")),
                pedidoId);
        when(conversas.quadro(empresa, OffsetDateTime.parse("2026-12-15T12:00:00Z")))
                .thenReturn(new Quadro(List.of(cartao), List.of(), List.of()));

        mvc.perform(get("/api/conversas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aguardandoHumano[0].conversaId").value(conversaId.toString()))
                .andExpect(jsonPath("$.aguardandoHumano[0].estado").value("AGUARDANDO_HUMANO"))
                .andExpect(jsonPath("$.aguardandoHumano[0].clienteId").value(clienteId.toString()))
                .andExpect(jsonPath("$.aguardandoHumano[0].nome").value("Ana"))
                .andExpect(jsonPath("$.aguardandoHumano[0].telefone").value("5511999990000"))
                .andExpect(jsonPath("$.aguardandoHumano[0].ultimaMensagem.texto").value("oi"))
                .andExpect(jsonPath("$.aguardandoHumano[0].ultimaMensagem.autor").value("CLIENTE"))
                .andExpect(jsonPath("$.aguardandoHumano[0].ultimaMensagem.criadoEm").value("2026-12-16T11:00:00Z"))
                .andExpect(jsonPath("$.aguardandoHumano[0].pedidoId").value(pedidoId.toString()))
                .andExpect(jsonPath("$.humano.length()").value(0))
                .andExpect(jsonPath("$.bot.length()").value(0));
    }

    @Test
    @DisplayName("GET do detalhe devolve 200 com o contrato JSON quando a conversa existe na empresa atual")
    void deveDevolverDetalhe_quandoConversaExiste() throws Exception {
        UUID conversaId = UUID.randomUUID();
        UUID clienteId = UUID.randomUUID();
        UUID pedidoId = UUID.randomUUID();
        when(empresaAtual.id()).thenReturn(empresa);
        when(conversas.detalhe(empresa, conversaId)).thenReturn(Optional.of(new ConversaDetalhe(conversaId,
                EstadoConversa.AGUARDANDO_HUMANO, clienteId, "Ana", "5511999990000",
                new UltimaMensagem("ok", AutorMensagem.BOT, OffsetDateTime.parse("2026-12-16T11:05:00Z")), pedidoId,
                List.of(MotivoChamado.PEDIDO_FINALIZADO, MotivoChamado.CLIENTE_PEDIU),
                OffsetDateTime.parse("2026-12-16T11:01:00Z"),
                new UltimaMensagem("oi", AutorMensagem.CLIENTE, OffsetDateTime.parse("2026-12-16T11:00:00Z")))));

        mvc.perform(get("/api/conversas/{conversaId}", conversaId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversaId").value(conversaId.toString()))
                .andExpect(jsonPath("$.estado").value("AGUARDANDO_HUMANO"))
                .andExpect(jsonPath("$.clienteId").value(clienteId.toString()))
                .andExpect(jsonPath("$.nome").value("Ana"))
                .andExpect(jsonPath("$.telefone").value("5511999990000"))
                .andExpect(jsonPath("$.ultimaMensagem.autor").value("BOT"))
                .andExpect(jsonPath("$.pedidoId").value(pedidoId.toString()))
                .andExpect(jsonPath("$.motivos[0]").value("PEDIDO_FINALIZADO"))
                .andExpect(jsonPath("$.motivos[1]").value("CLIENTE_PEDIU"))
                .andExpect(jsonPath("$.chamadoCriadoEm").value("2026-12-16T11:01:00Z"))
                .andExpect(jsonPath("$.ultimaMensagemDoCliente.texto").value("oi"))
                .andExpect(jsonPath("$.ultimaMensagemDoCliente.autor").value("CLIENTE"));
    }

    @Test
    @DisplayName("GET do detalhe responde 404 com erro fixo quando a conversa não existe na empresa atual")
    void deveResponder404ComErroFixo_quandoDetalheVazio() throws Exception {
        UUID conversaId = UUID.randomUUID();
        when(empresaAtual.id()).thenReturn(empresa);
        when(conversas.detalhe(empresa, conversaId)).thenReturn(Optional.empty());

        mvc.perform(get("/api/conversas/{conversaId}", conversaId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Conversa não encontrada."));
    }

    @Test
    @DisplayName("T12 id que não é UUID responde 400 com erro fixo, sem repetir o valor nem chamar o serviço")
    void deveResponder400ComErroFixo_quandoIdMalformado() throws Exception {
        mvc.perform(get("/api/conversas/{conversaId}", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id inválido."));
        verify(conversas, never()).detalhe(any(), any());
    }

    @Test
    @DisplayName("GET de eventos inscreve o painel na empresa atual, nunca em outra")
    void deveInscreverNaEmpresaAtual_quandoGetEventos() throws Exception {
        when(empresaAtual.id()).thenReturn(empresa);
        when(canal.inscrever(empresa)).thenReturn(new SseEmitter());

        mvc.perform(get("/api/conversas/eventos").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));
        verify(canal).inscrever(empresa);
        verifyNoInteractions(conversas);
    }

    @Test
    @DisplayName("GET de chamados devolve os chamados abertos da empresa atual")
    void deveRetornarChamadosAbertosDaEmpresaAtual_quandoGetChamados() throws Exception {
        UUID chamadoId = UUID.randomUUID();
        UUID clienteId = UUID.randomUUID();
        UUID pedidoId = UUID.randomUUID();
        when(empresaAtual.id()).thenReturn(empresa);
        when(conversas.chamadosAbertos(empresa)).thenReturn(List.of(new ChamadoResumo(chamadoId, UUID.randomUUID(),
                clienteId, pedidoId, List.of(MotivoChamado.PEDIDO_FINALIZADO, MotivoChamado.CLIENTE_PEDIU),
                OffsetDateTime.parse("2026-12-14T10:00:00Z"))));

        mvc.perform(get("/api/chamados"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(chamadoId.toString()))
                .andExpect(jsonPath("$[0].clienteId").value(clienteId.toString()))
                .andExpect(jsonPath("$[0].pedidoId").value(pedidoId.toString()))
                .andExpect(jsonPath("$[0].motivos[0]").value("PEDIDO_FINALIZADO"))
                .andExpect(jsonPath("$[0].motivos[1]").value("CLIENTE_PEDIU"));
        verify(conversas).chamadosAbertos(empresa);
    }

    @Test
    @DisplayName("POST de assumir responde 204 e assume a conversa na empresa atual")
    void deveResponder204EAssumirNaEmpresaAtual_quandoPostAssumir() throws Exception {
        UUID conversaId = UUID.randomUUID();
        when(empresaAtual.id()).thenReturn(empresa);

        mvc.perform(post("/api/conversas/{conversaId}/assumir", conversaId))
                .andExpect(status().isNoContent());
        verify(conversas).assumir(empresa, conversaId);
    }

    @Test
    @DisplayName("POST de assumir responde 404 com o erro da exceção quando a conversa não existe na empresa atual")
    void deveResponder404ComErro_quandoAssumirConversaNaoEncontrada() throws Exception {
        UUID conversaId = UUID.randomUUID();
        when(empresaAtual.id()).thenReturn(empresa);
        doThrow(new ConversaNaoEncontradaException()).when(conversas).assumir(empresa, conversaId);

        mvc.perform(post("/api/conversas/{conversaId}/assumir", conversaId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Conversa não encontrada."));
    }

    @Test
    @DisplayName("POST de assumir responde 409 com o erro da exceção quando a conversa não aguarda atendente")
    void deveResponder409ComErro_quandoConversaNaoAguardaAtendente() throws Exception {
        UUID conversaId = UUID.randomUUID();
        when(empresaAtual.id()).thenReturn(empresa);
        doThrow(new ConversaNaoAguardaAtendenteException()).when(conversas).assumir(empresa, conversaId);

        mvc.perform(post("/api/conversas/{conversaId}/assumir", conversaId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Esta conversa não está aguardando atendente"));
    }

    @Test
    @DisplayName("POST de assumir com id que não é UUID responde 400 com erro fixo, sem chamar o serviço")
    void deveResponder400SemChamarOServico_quandoIdDoAssumirMalformado() throws Exception {
        mvc.perform(post("/api/conversas/abc/assumir"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id inválido."));
        verify(conversas, never()).assumir(any(), any());
    }
}
