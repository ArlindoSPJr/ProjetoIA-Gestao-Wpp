package app.gestaoIAWpp.produto;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** Produto inexistente ou de outra empresa: para quem pede, é a mesma coisa (404, RN19). */
public class ProdutoNaoEncontradoException extends RuntimeException implements ErroDeNegocio {

    public ProdutoNaoEncontradoException() {
        super("Produto não encontrado.");
    }
}
