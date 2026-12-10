package app.gestaoIAWpp.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

class ToolCallbackMonitoradoTest {

    static Stream<Arguments> contextosSemRegistro() {
        return Stream.of(
                Arguments.of((ToolContext) null),
                Arguments.of(new ToolContext(Map.of())));
    }

    @ParameterizedTest
    @MethodSource("contextosSemRegistro")
    void deveLancarIllegalState_quandoRegistroAusenteDoContexto(ToolContext ctx) {
        ToolCallback alvo = mock(ToolCallback.class);
        ToolCallback monitorado = ToolCallbackMonitorado.envolver(new ToolCallback[] {alvo})[0];

        assertThatThrownBy(() -> monitorado.call("{}", ctx))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(RegistroTurno.CHAVE);
        verify(alvo, never()).call(any(), any());
    }

    @Test
    void deveClassificarFalhaTecnica_quandoToolLancaExcecaoSemEmbrulhar() {
        IllegalStateException direta = new IllegalStateException("x");
        ToolCallback alvo = mock(ToolCallback.class);
        when(alvo.getToolDefinition()).thenReturn(
                ToolDefinition.builder().name("ver_carrinho").description("d").inputSchema("{}").build());
        when(alvo.call(any(), any())).thenThrow(direta);
        RegistroTurno registro = new RegistroTurno();
        registro.iniciarIteracao();
        registro.concluirIteracao("tool_use", 0, 0, 0, 0, List.of(new ToolPedidaResponse("ver_carrinho", "{}")));
        ToolContext ctx = new ToolContext(Map.of(RegistroTurno.CHAVE, registro));
        ToolCallback monitorado = ToolCallbackMonitorado.envolver(new ToolCallback[] {alvo})[0];

        assertThatThrownBy(() -> monitorado.call("{}", ctx))
                .isInstanceOf(FalhaTecnicaNaToolException.class)
                .extracting(Throwable::getCause).isSameAs(direta);
        assertThat(registro.iteracoes().get(0).toolsPedidas()).singleElement()
                .isEqualTo(new ToolPedidaResponse("ver_carrinho", "{}", StatusTool.FALHA_TECNICA, "IllegalStateException"));
    }
}
