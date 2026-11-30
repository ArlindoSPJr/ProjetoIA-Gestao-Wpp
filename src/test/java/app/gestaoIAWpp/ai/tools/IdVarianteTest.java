package app.gestaoIAWpp.ai.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.gestaoIAWpp.produto.VarianteNaoEncontradaException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IdVarianteTest {

    @Test
    void deveDevolverOUuid_quandoTextoEhUuid() {
        UUID id = UUID.randomUUID();

        assertThat(IdVariante.de(id.toString())).isEqualTo(id);
    }

    @Test
    void deveLancarVarianteNaoEncontrada_quandoTextoNaoEhUuid() {
        assertThatThrownBy(() -> IdVariante.de("P001"))
                .isInstanceOf(VarianteNaoEncontradaException.class)
                .hasMessage("Variante P001 não encontrada.");
    }

    @Test
    void deveLancarVarianteNaoEncontrada_quandoTextoEhNulo() {
        assertThatThrownBy(() -> IdVariante.de(null))
                .isInstanceOf(VarianteNaoEncontradaException.class)
                .hasMessage("Variante null não encontrada.");
    }
}
