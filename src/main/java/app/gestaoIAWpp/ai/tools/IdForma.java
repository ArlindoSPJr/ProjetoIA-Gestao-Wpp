package app.gestaoIAWpp.ai.tools;

import java.util.UUID;

/** Conversão do id de forma de entrega ou de pagamento que o modelo manda como texto. */
final class IdForma {

    private IdForma() {
    }

    /**
     * O modelo manda o id como texto. Nulo ou em branco significa "ainda não informado" e devolve nulo. Texto que
     * não é UUID (ex.: "PIX") é argumento inválido, com uma mensagem que o orienta a usar o id de
     * {@code consultar_formas_entrega_pagamento}, em vez de vazar um erro de conversão.
     */
    public static UUID de(String texto, String campo) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(texto.trim());
        } catch (IllegalArgumentException e) {
            throw new ArgumentoInvalidoException(
                    campo + " inválido. Use um id retornado por consultar_formas_entrega_pagamento.");
        }
    }
}
