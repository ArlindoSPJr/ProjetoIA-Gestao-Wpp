package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** O pedido não existe ou é de outra empresa; os dois casos são indistinguíveis de fora (RN03). */
public class PedidoNaoEncontradoException extends RuntimeException implements ErroDeNegocio {

    public PedidoNaoEncontradoException() {
        super("Pedido não encontrado.");
    }
}
