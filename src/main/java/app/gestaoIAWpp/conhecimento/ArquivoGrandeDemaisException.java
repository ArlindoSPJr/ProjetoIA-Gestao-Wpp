package app.gestaoIAWpp.conhecimento;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** O arquivo enviado passa de 10 MB (RN02). */
public class ArquivoGrandeDemaisException extends RuntimeException implements ErroDeNegocio {

    public ArquivoGrandeDemaisException() {
        super("O arquivo passa de 10 MB.");
    }
}
