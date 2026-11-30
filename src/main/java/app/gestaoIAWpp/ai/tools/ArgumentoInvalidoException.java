package app.gestaoIAWpp.ai.tools;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** Argumento de tool que o modelo mandou num formato inválido; a mensagem volta ao modelo para ele corrigir. */
class ArgumentoInvalidoException extends RuntimeException implements ErroDeNegocio {

    ArgumentoInvalidoException(String mensagem) {
        super(mensagem);
    }
}
