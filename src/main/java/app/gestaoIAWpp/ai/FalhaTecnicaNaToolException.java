package app.gestaoIAWpp.ai;

/**
 * Falha técnica dentro de uma tool: interrompe o turno. Não estende {@code ToolExecutionException} de
 * propósito, para o Spring AI não a transformar em texto e devolvê-la ao modelo. {@link #getCause()} é a
 * exceção real (para o log); a mensagem dela nunca vai para o modelo nem para a observação.
 */
class FalhaTecnicaNaToolException extends RuntimeException {

    private final String nomeTool;

    FalhaTecnicaNaToolException(String nomeTool, Throwable causa) {
        super("Falha técnica na tool " + nomeTool, causa);
        this.nomeTool = nomeTool;
    }

    String nomeTool() {
        return nomeTool;
    }
}
