package app.gestaoIAWpp.conhecimento;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** O arquivo enviado não é PDF, PNG nem JPEG (o tipo vem dos primeiros bytes, RN01). */
public class TipoArquivoNaoSuportadoException extends RuntimeException implements ErroDeNegocio {

    public TipoArquivoNaoSuportadoException() {
        super("Envie um PDF, PNG ou JPEG.");
    }
}
