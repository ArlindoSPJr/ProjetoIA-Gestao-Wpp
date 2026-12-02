package app.gestaoIAWpp.conhecimento;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** O modelo não conseguiu ler o documento inteiro: a resposta foi cortada, veio vazia ou a API recusou o arquivo (RN03). */
public class DocumentoNaoLidoException extends RuntimeException implements ErroDeNegocio {

    public DocumentoNaoLidoException() {
        super("Não foi possível ler o documento inteiro. Ele pode ser grande demais ou estar protegido; "
                + "divida em partes ou envie outro arquivo.");
    }
}
