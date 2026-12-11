package app.gestaoIAWpp.ai;

import static app.gestaoIAWpp.ai.ContextoTool.CHAVE_EMPRESA_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.ai.tools.ConhecimentoTool;
import app.gestaoIAWpp.conhecimento.ConhecimentoService;
import app.gestaoIAWpp.conhecimento.FalhaEmbeddingException;
import app.gestaoIAWpp.conhecimento.PerguntaInvalidaException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;

class ConhecimentoToolMonitoradaTest {

    private static final String NOME_TOOL = "consultar_base_conhecimento";

    private ConhecimentoService servico;
    private ToolCallback monitorado;
    private RegistroTurno registro;
    private ToolContext ctx;

    @BeforeEach
    void setUp() {
        servico = mock(ConhecimentoService.class);
        ToolRegistry registry = new ToolRegistry(List.of(new ConhecimentoTool(servico)));
        monitorado = ToolCallbackMonitorado.envolver(registry.callbacks())[0];
        registro = new RegistroTurno();
        registro.iniciarIteracao();
        registro.concluirIteracao("tool_use", 0, 0, 0, 0, List.of(new ToolPedidaResponse(NOME_TOOL, "{}")));
        ctx = new ToolContext(Map.of(CHAVE_EMPRESA_ID, UUID.randomUUID(), RegistroTurno.CHAVE, registro));
    }

    @Test
    void deveRegistrarErroDeNegocioEDevolverAMensagem_quandoPerguntaEmBranco() {
        when(servico.buscar(any(), any())).thenThrow(new PerguntaInvalidaException());

        String saida = monitorado.call("{\"pergunta\":\"\"}", ctx);

        assertThat(saida).isEqualTo("Informe a pergunta sobre a loja.");
        assertThat(registro.iteracoes().get(0).toolsPedidas()).singleElement()
                .isEqualTo(new ToolPedidaResponse(NOME_TOOL, "{}", StatusTool.ERRO_NEGOCIO,
                        "Informe a pergunta sobre a loja."));
    }

    @Test
    void deveInterromperOTurno_quandoBuscaFalhaTecnicamente() {
        FalhaEmbeddingException falha = new FalhaEmbeddingException("Voyage 503");
        when(servico.buscar(any(), any())).thenThrow(falha);

        assertThatThrownBy(() -> monitorado.call("{\"pergunta\":\"posso trocar?\"}", ctx))
                .isInstanceOf(FalhaTecnicaNaToolException.class)
                .hasCauseInstanceOf(FalhaEmbeddingException.class);
        assertThat(registro.iteracoes().get(0).toolsPedidas()).singleElement()
                .isEqualTo(new ToolPedidaResponse(NOME_TOOL, "{}", StatusTool.FALHA_TECNICA,
                        "FalhaEmbeddingException"));
    }
}
