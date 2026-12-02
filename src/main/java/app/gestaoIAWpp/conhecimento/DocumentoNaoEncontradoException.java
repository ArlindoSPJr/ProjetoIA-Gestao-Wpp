package app.gestaoIAWpp.conhecimento;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** Não existe documento com esse id na loja. */
public class DocumentoNaoEncontradoException extends RuntimeException implements ErroDeNegocio {

    public DocumentoNaoEncontradoException() {
        super("Documento não encontrado.");
    }
}
