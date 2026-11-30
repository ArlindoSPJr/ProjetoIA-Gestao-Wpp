package app.gestaoIAWpp.ai;

/** Desfecho de uma tool pedida pelo modelo. Nasce {@code NAO_EXECUTADA} e muda quando a tool roda. */
public enum StatusTool {
    OK,
    ERRO_NEGOCIO,
    FALHA_TECNICA,
    NAO_EXECUTADA
}
