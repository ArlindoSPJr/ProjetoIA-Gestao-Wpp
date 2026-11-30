package app.gestaoIAWpp.ai.tools;

import app.gestaoIAWpp.produto.VarianteNaoEncontradaException;
import java.util.UUID;

/** Conversão do id de variante que o modelo manda como texto. */
final class IdVariante {

    private IdVariante() {
    }

    /**
     * O modelo manda o id como texto. Texto que não é UUID (ex.: "P001", "") é tratado como variante
     * inexistente, com a mesma mensagem, em vez de vazar um erro de conversão.
     */
    public static UUID de(String texto) {
        try {
            return UUID.fromString(String.valueOf(texto));
        } catch (IllegalArgumentException e) {
            throw new VarianteNaoEncontradaException(texto);
        }
    }
}
