package app.gestaoIAWpp.conhecimento;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** O documento a cadastrar viola uma regra (título, texto ou origem). */
public class DocumentoInvalidoException extends RuntimeException implements ErroDeNegocio {

    public DocumentoInvalidoException(String mensagem) {
        super(mensagem);
    }
}
