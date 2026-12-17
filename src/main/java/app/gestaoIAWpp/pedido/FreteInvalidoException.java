package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** O frete informado na validação está ausente, é proibido para a forma de entrega ou está fora da faixa (RN05). */
public class FreteInvalidoException extends RuntimeException implements ErroDeNegocio {

    public FreteInvalidoException(String mensagem) {
        super(mensagem);
    }
}
