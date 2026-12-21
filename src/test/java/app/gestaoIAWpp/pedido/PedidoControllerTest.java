package app.gestaoIAWpp.pedido;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PedidoController.class)
class PedidoControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean PedidoService pedidos;
    @MockitoBean EmpresaAtual empresaAtual;

    @Test
    @DisplayName("T60 validar com item fora de venda responde 409 com a mensagem no corpo")
    void deveResponder409ComOsNomes_quandoValidarTemItemIndisponivel() throws Exception {
        when(pedidos.validar(any(), any(), any()))
                .thenThrow(ItensIndisponiveisException.aoValidar(List.of("Camisa Polo (Azul / M)")));

        mvc.perform(post("/api/pedidos/{id}/validar", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"frete\":10.00}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Há itens que não estão mais à venda: Camisa Polo (Azul / M)."));
    }
}
