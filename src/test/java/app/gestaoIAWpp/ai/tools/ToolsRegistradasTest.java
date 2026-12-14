package app.gestaoIAWpp.ai.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import app.gestaoIAWpp.ai.AgentTool;
import app.gestaoIAWpp.ai.ToolRegistry;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import app.gestaoIAWpp.conhecimento.ConhecimentoService;
import app.gestaoIAWpp.conversa.ConversaService;
import app.gestaoIAWpp.pedido.PedidoService;
import app.gestaoIAWpp.produto.ProdutoService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;

class ToolsRegistradasTest {

    private static final String BASE_CONHECIMENTO = "consultar_base_conhecimento";
    private static final String CONSULTAR_FORMAS = "consultar_formas_entrega_pagamento";
    private static final String FINALIZAR_PEDIDO = "finalizar_pedido";
    private static final String CHAMAR_ATENDENTE = "chamar_atendente";

    @Test
    void deveRegistrarAsToolsNovasNaOrdemDoOrder_quandoRegistryMonta() {
        List<AgentTool> tools = new ArrayList<>(List.of(
                new ProdutoTool(mock(ProdutoService.class)),
                new CarrinhoTool(mock(CarrinhoService.class)),
                new ConhecimentoTool(mock(ConhecimentoService.class)),
                new PedidoTool(mock(PedidoService.class)),
                new AtendenteTool(mock(ConversaService.class))));
        Collections.shuffle(tools, new Random(42));
        AnnotationAwareOrderComparator.sort(tools);

        ToolRegistry registry = new ToolRegistry(tools);

        List<String> nomes = Arrays.stream(registry.callbacks())
                .map(ToolCallback::getToolDefinition)
                .map(definicao -> definicao.name())
                .toList();
        assertThat(nomes).contains(CONSULTAR_FORMAS, FINALIZAR_PEDIDO, CHAMAR_ATENDENTE);
        assertThat(nomes.indexOf(CONSULTAR_FORMAS)).isGreaterThan(nomes.indexOf(BASE_CONHECIMENTO));
        assertThat(nomes.indexOf(FINALIZAR_PEDIDO)).isGreaterThan(nomes.indexOf(BASE_CONHECIMENTO));
        assertThat(nomes.indexOf(CONSULTAR_FORMAS)).isLessThan(nomes.indexOf(CHAMAR_ATENDENTE));
        assertThat(nomes.indexOf(FINALIZAR_PEDIDO)).isLessThan(nomes.indexOf(CHAMAR_ATENDENTE));
    }
}
