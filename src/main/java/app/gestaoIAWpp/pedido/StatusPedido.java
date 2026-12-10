package app.gestaoIAWpp.pedido;

/** Ciclo de vida do pedido. Nasce {@code AGUARDANDO_VALIDACAO}, quando o atendente ainda não o validou. */
public enum StatusPedido {
    AGUARDANDO_VALIDACAO,
    AGUARDANDO_PAGAMENTO,
    CONCLUIDO,
    CANCELADO
}
