package app.gestaoIAWpp.produto;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** Categoria inexistente ou de outra empresa: para quem pede, é a mesma coisa (404, RN19). */
public class CategoriaNaoEncontradaException extends RuntimeException implements ErroDeNegocio {

    public CategoriaNaoEncontradaException() {
        super("Categoria não encontrada.");
    }
}
