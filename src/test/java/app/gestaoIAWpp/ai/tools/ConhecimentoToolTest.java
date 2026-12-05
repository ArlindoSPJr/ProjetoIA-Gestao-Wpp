package app.gestaoIAWpp.ai.tools;

import static app.gestaoIAWpp.ai.ContextoTool.CHAVE_EMPRESA_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.ai.ToolRegistry;
import app.gestaoIAWpp.conhecimento.ConhecimentoService;
import app.gestaoIAWpp.conhecimento.TrechoEncontrado;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ConhecimentoToolTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final UUID EMPRESA = UUID.randomUUID();
    private static final String NOME_TOOL = "consultar_base_conhecimento";
    private static final String ENTRADA = "{\"pergunta\":\"posso trocar?\"}";

    private ConhecimentoService servico;
    private ToolCallback callback;
    private ToolContext ctx;

    @BeforeEach
    void setUp() {
        servico = mock(ConhecimentoService.class);
        var registry = new ToolRegistry(List.of(new ConhecimentoTool(servico)));
        callback = Arrays.stream(registry.callbacks())
                .filter(c -> c.getToolDefinition().name().equals(NOME_TOOL))
                .findFirst().orElseThrow();
        ctx = new ToolContext(Map.of(CHAVE_EMPRESA_ID, EMPRESA));
    }

    @Test
    void deveDevolverTitulosSecoesETextosSemIds_quandoHaTrechos() {
        when(servico.buscar(EMPRESA, "posso trocar?")).thenReturn(List.of(
                new TrechoEncontrado("Política", "Trocas > Prazo", "Trocas em até 7 dias."),
                new TrechoEncontrado("FAQ", "Pagamento", "Aceitamos Pix.")));

        String saida = callback.call(ENTRADA, ctx);

        assertThat(saida).isEqualTo("{\"trechos\":["
                + "{\"titulo\":\"Política\",\"secao\":\"Trocas > Prazo\",\"texto\":\"Trocas em até 7 dias.\"},"
                + "{\"titulo\":\"FAQ\",\"secao\":\"Pagamento\",\"texto\":\"Aceitamos Pix.\"}]}");
        verify(servico).buscar(EMPRESA, "posso trocar?");
    }

    @Test
    void deveDevolverListaVaziaEMensagemFixa_quandoNaoHaTrechos() {
        when(servico.buscar(EMPRESA, "posso trocar?")).thenReturn(List.of());

        String saida = callback.call(ENTRADA, ctx);

        assertThat(saida).isEqualTo(
                "{\"trechos\":[],\"mensagem\":\"Nenhuma informação sobre isso na base da loja.\"}");
    }

    @Test
    void deveDescreverOParametroDeFormaNeutra() {
        JsonNode propriedades = MAPPER.readTree(callback.getToolDefinition().inputSchema()).get("properties");

        assertThat(propriedades.propertyNames()).containsExactly("pergunta");
        assertThat(propriedades.get("pergunta").get("description").asString())
                .isEqualTo("Pergunta sobre uma regra ou informação da loja.");
    }
}
