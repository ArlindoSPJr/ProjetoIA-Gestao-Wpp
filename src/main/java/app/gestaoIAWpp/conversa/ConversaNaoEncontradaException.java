package app.gestaoIAWpp.conversa;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** A conversa não existe na empresa (ou é de outra): o isolamento por empresa devolve o mesmo erro nos dois casos. */
public class ConversaNaoEncontradaException extends RuntimeException implements ErroDeNegocio {

    public ConversaNaoEncontradaException() {
        super("Conversa não encontrada.");
    }
}
