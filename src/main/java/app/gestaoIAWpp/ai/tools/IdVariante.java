package app.gestaoIAWpp.ai.tools;

import java.util.UUID;

/** Conversão do id de variante que o modelo manda como texto. */
final class IdVariante {

    private IdVariante() {
    }

    /**
     * O modelo manda o id como texto. Texto que não é UUID (ex.: "P001", "", nulo) é argumento inválido,
     * com uma mensagem que o orienta a usar o id de {@code consultar_produto}, em vez de vazar um erro de
     * conversão.
     */
    public static UUID de(String texto) {
        try {
            return UUID.fromString(String.valueOf(texto));
        } catch (IllegalArgumentException e) {
            throw new ArgumentoInvalidoException("varianteId inválido. Use um id retornado por consultar_produto.");
        }
    }
}
