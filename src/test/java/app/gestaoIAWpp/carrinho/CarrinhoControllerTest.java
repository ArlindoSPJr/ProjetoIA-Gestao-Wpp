package app.gestaoIAWpp.carrinho;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CarrinhoController.class)
class CarrinhoControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean CarrinhoService carrinhos;
    @MockitoBean EmpresaAtual empresaAtual;

    private final UUID empresa = UUID.randomUUID();
    private final UUID cliente = UUID.randomUUID();

    @Test
    @DisplayName("RN04a soma as quantidades dos itens e devolve o total e o contrato JSON da empresa atual")
    void deveSomarQuantidadesETotal_quandoCarrinhoTemDoisItens() throws Exception {
        UUID camisa = UUID.randomUUID();
        UUID polo = UUID.randomUUID();
        when(empresaAtual.id()).thenReturn(empresa);
        when(carrinhos.ver(empresa, cliente)).thenReturn(new CarrinhoResumo(List.of(
                new ItemCarrinhoResumo(camisa, "Camisa Básica Preta M", new BigDecimal("49.90"), 2, true),
                new ItemCarrinhoResumo(polo, "Camisa Polo Branca G", new BigDecimal("79.90"), 1, false)),
                new BigDecimal("99.80")));

        mvc.perform(get("/api/carrinhos").param("clienteId", cliente.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clienteId").value(cliente.toString()))
                .andExpect(jsonPath("$.quantidadeItens").value(3))
                .andExpect(jsonPath("$.total").value(99.80))
                .andExpect(jsonPath("$.itens.length()").value(2))
                .andExpect(jsonPath("$.itens[0].varianteId").value(camisa.toString()))
                .andExpect(jsonPath("$.itens[0].nome").value("Camisa Básica Preta M"))
                .andExpect(jsonPath("$.itens[0].precoUnitario").value(49.90))
                .andExpect(jsonPath("$.itens[0].quantidade").value(2))
                .andExpect(jsonPath("$.itens[0].subtotal").value(99.80))
                .andExpect(jsonPath("$.itens[0].disponivel").value(true))
                .andExpect(jsonPath("$.itens[1].varianteId").value(polo.toString()))
                .andExpect(jsonPath("$.itens[1].quantidade").value(1))
                .andExpect(jsonPath("$.itens[1].subtotal").value(79.90))
                .andExpect(jsonPath("$.itens[1].disponivel").value(false));
    }

    @Test
    @DisplayName("RN04a devolve zero itens, total 0 e lista vazia quando o serviço devolve o carrinho vazio")
    void deveDevolverVazio_quandoServicoDevolveCarrinhoVazio() throws Exception {
        when(empresaAtual.id()).thenReturn(empresa);
        when(carrinhos.ver(empresa, cliente)).thenReturn(new CarrinhoResumo(List.of(), BigDecimal.ZERO));

        mvc.perform(get("/api/carrinhos").param("clienteId", cliente.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clienteId").value(cliente.toString()))
                .andExpect(jsonPath("$.quantidadeItens").value(0))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.itens.length()").value(0));
        verify(carrinhos).ver(empresa, cliente);
    }

    @ParameterizedTest(name = "clienteId=\"{0}\"")
    @ValueSource(strings = {"", "abc"})
    @DisplayName("RN04a responde 400 com erro fixo, sem repetir o valor nem chamar o serviço, quando clienteId é vazio ou malformado")
    void deveResponder400ComErroFixo_quandoClienteIdVazioOuMalformado(String valor) throws Exception {
        mvc.perform(get("/api/carrinhos").param("clienteId", valor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id de cliente inválido."));
        verifyNoInteractions(carrinhos);
    }

    @Test
    @DisplayName("RN04a responde 400 com erro fixo e sem chamar o serviço quando clienteId está ausente")
    void deveResponder400ComErroFixo_quandoClienteIdAusente() throws Exception {
        mvc.perform(get("/api/carrinhos"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Id de cliente inválido."));
        verifyNoInteractions(carrinhos);
    }
}
