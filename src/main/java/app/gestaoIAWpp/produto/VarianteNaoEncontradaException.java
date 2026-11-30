package app.gestaoIAWpp.produto;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** Variante inexistente, inativa, de produto inativo ou de outra empresa: para quem pergunta, é a mesma coisa. */
public class VarianteNaoEncontradaException extends RuntimeException implements ErroDeNegocio {

    public VarianteNaoEncontradaException() {
        super("Variante não encontrada.");
    }
}
