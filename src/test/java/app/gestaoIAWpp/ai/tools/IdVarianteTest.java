package app.gestaoIAWpp.ai.tools;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * UUID válido e texto que não é UUID ("P001", "") já são cobertos pelo {@code CaracterizacaoToolsTest},
 * que passa pelas tools. Aqui fica a partição que ele não exercita: texto nulo.
 */
class IdVarianteTest {

    @Test
    void deveLancarArgumentoInvalido_quandoTextoEhNulo() {
        assertThatThrownBy(() -> IdVariante.de(null))
                .isInstanceOf(ArgumentoInvalidoException.class)
                .hasMessage("varianteId inválido. Use um id retornado por consultar_produto.");
    }
}
