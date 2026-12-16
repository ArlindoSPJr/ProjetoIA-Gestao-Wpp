package app.gestaoIAWpp.conversa;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** A conversa não está em AGUARDANDO_HUMANO: já foi assumida por outro atendente ou nunca pediu um (RN07). */
public class ConversaNaoAguardaAtendenteException extends RuntimeException implements ErroDeNegocio {

    public ConversaNaoAguardaAtendenteException() {
        super("Esta conversa não está aguardando atendente");
    }
}
