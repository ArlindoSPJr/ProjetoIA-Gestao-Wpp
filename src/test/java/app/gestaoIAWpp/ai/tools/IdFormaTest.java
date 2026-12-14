package app.gestaoIAWpp.ai.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class IdFormaTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void deveDevolverNulo_quandoTextoEhNuloOuEmBranco(String texto) {
        assertThat(IdForma.de(texto, "formaEntregaId")).isNull();
    }

    @Test
    void deveDevolverUuid_quandoTextoEhUuidComEspacos() {
        UUID uuid = UUID.randomUUID();

        assertThat(IdForma.de(" " + uuid + " ", "formaEntregaId")).isEqualTo(uuid);
    }

    @Test
    void deveLancarArgumentoInvalido_quandoTextoNaoEhUuid() {
        assertThatThrownBy(() -> IdForma.de("PIX", "formaPagamentoId"))
                .isInstanceOf(ArgumentoInvalidoException.class)
                .hasMessage("formaPagamentoId inválido. Use um id retornado por consultar_formas_entrega_pagamento.");
    }
}
