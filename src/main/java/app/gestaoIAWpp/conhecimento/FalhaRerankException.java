package app.gestaoIAWpp.conhecimento;

/** Falha técnica ao reordenar trechos na Voyage (erro HTTP, rede ou resposta incoerente). Nunca carrega a chave nem o corpo da resposta. */
public class FalhaRerankException extends RuntimeException {

    public FalhaRerankException(String mensagem) {
        super(mensagem);
    }
}
