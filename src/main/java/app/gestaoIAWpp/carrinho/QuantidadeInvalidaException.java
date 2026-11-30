package app.gestaoIAWpp.carrinho;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** Quantidade ausente ou menor que 1 ao adicionar ou remover itens do carrinho. */
public class QuantidadeInvalidaException extends IllegalArgumentException implements ErroDeNegocio {

    public QuantidadeInvalidaException() {
        super("Quantidade deve ser maior que zero.");
    }
}
