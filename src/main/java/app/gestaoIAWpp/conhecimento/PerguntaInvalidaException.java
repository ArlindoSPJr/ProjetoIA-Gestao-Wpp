package app.gestaoIAWpp.conhecimento;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** A pergunta da busca está vazia. */
public class PerguntaInvalidaException extends RuntimeException implements ErroDeNegocio {

    public PerguntaInvalidaException() {
        super("Informe a pergunta sobre a loja.");
    }
}
