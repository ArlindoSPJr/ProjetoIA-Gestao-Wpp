package app.gestaoIAWpp.ai;

/**
 * Uma tool pedida pelo modelo numa iteração: nome, entrada em JSON e desfecho. {@code erro} só vem
 * preenchido em {@code ERRO_NEGOCIO} (mensagem) e {@code FALHA_TECNICA} (nome da classe da exceção).
 */
public record ToolPedidaResponse(String nome, String entradaJson, StatusTool status, String erro) {

    /** Tool recém-pedida, ainda não executada. */
    public ToolPedidaResponse(String nome, String entradaJson) {
        this(nome, entradaJson, StatusTool.NAO_EXECUTADA, null);
    }
}
