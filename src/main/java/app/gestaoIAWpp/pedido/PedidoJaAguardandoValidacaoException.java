package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** O cliente já tem um pedido aguardando validação; só um por vez (RN04). */
public class PedidoJaAguardandoValidacaoException extends RuntimeException implements ErroDeNegocio {

    public PedidoJaAguardandoValidacaoException() {
        super("Você já tem um pedido aguardando validação do atendente.");
    }
}
