package app.gestaoIAWpp.ai.tools;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.gestaoIAWpp.produto.VarianteNaoEncontradaException;
import org.junit.jupiter.api.Test;

/**
 * UUID válido e texto que não é UUID ("P001", "") já são cobertos pelo {@code CaracterizacaoToolsTest},
 * que passa pelas tools. Aqui fica a partição que ele não exercita: texto nulo.
 */
class IdVarianteTest {

    @Test
    void deveLancarVarianteNaoEncontrada_quandoTextoEhNulo() {
        assertThatThrownBy(() -> IdVariante.de(null))
                .isInstanceOf(VarianteNaoEncontradaException.class)
                .hasMessage("Variante null não encontrada.");
    }
}
