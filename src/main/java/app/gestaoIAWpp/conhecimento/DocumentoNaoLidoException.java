package app.gestaoIAWpp.conhecimento;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/**
 * O modelo não conseguiu ler o documento inteiro (RN03): a resposta foi cortada por limite de tokens ou a API recusou o
 * arquivo com HTTP 400. Uma resposta sem texto não lança: a transcrição volta vazia.
 */
public class DocumentoNaoLidoException extends RuntimeException implements ErroDeNegocio {

    public DocumentoNaoLidoException() {
        super("Não foi possível ler o documento inteiro. Ele pode ser grande demais ou estar protegido; "
                + "divida em partes ou envie outro arquivo.");
    }
}
