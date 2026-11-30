package app.gestaoIAWpp.ai;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;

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
}
