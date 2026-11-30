package app.gestaoIAWpp.carrinho;

import app.gestaoIAWpp.comum.ErroDeNegocio;

public class ItemNaoEstaNoCarrinhoException extends RuntimeException implements ErroDeNegocio {

    public ItemNaoEstaNoCarrinhoException() {
        super("Este item não está no carrinho.");
    }
}
