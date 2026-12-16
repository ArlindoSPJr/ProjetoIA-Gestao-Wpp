package app.gestaoIAWpp.conversa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Contexto sem nenhum bean {@code Clock}, como na produção: o controller cai no relógio do sistema. */
@WebMvcTest(ConversaController.class)
class ConversaControllerRelogioTest {

    @Autowired MockMvc mvc;
    @MockitoBean ConversaService conversas;
    @MockitoBean CanalAtendimento canal;
    @MockitoBean EmpresaAtual empresaAtual;

    @Test
    @DisplayName("sem Clock no contexto, o quadro usa o relógio do sistema para a janela de 24h")
    void deveUsarORelogioDoSistema_quandoNaoHaClockNoContexto() throws Exception {
        UUID empresa = UUID.randomUUID();
        when(empresaAtual.id()).thenReturn(empresa);
        when(conversas.quadro(org.mockito.ArgumentMatchers.eq(empresa), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new Quadro(List.of(), List.of(), List.of()));

        OffsetDateTime antes = OffsetDateTime.now().minusHours(24);
        mvc.perform(get("/api/conversas")).andExpect(status().isOk());
        OffsetDateTime depois = OffsetDateTime.now().minusHours(24);

        ArgumentCaptor<OffsetDateTime> desde = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(conversas).quadro(org.mockito.ArgumentMatchers.eq(empresa), desde.capture());
        assertThat(desde.getValue()).isAfterOrEqualTo(antes).isBeforeOrEqualTo(depois);
    }
}
