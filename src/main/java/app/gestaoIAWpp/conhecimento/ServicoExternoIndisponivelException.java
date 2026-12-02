package app.gestaoIAWpp.conhecimento;

/** Falha técnica de um serviço externo (o modelo de extração ou de estruturação). Não é erro de negócio. */
public class ServicoExternoIndisponivelException extends RuntimeException {

    public ServicoExternoIndisponivelException(Throwable causa) {
        super("Serviço externo indisponível.", causa);
    }
}
