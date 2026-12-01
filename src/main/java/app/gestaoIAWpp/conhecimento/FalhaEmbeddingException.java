package app.gestaoIAWpp.conhecimento;

/** Falha técnica ao gerar embeddings (erro da Voyage, rede ou resposta inconsistente). Nunca carrega a chave nem o corpo da resposta. */
public class FalhaEmbeddingException extends RuntimeException {

    public FalhaEmbeddingException(String mensagem) {
        super(mensagem);
    }
}
