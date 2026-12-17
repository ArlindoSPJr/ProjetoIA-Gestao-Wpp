package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** O status atual do pedido não permite a ação pedida; a mensagem diz qual era o status esperado (RN04, RN08). */
public class StatusPedidoNaoPermiteException extends RuntimeException implements ErroDeNegocio {

    public StatusPedidoNaoPermiteException(String mensagem) {
        super(mensagem);
    }
}
