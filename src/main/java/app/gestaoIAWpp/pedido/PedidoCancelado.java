package app.gestaoIAWpp.pedido;

import java.util.UUID;

/**
 * Evento publicado quando o pedido é cancelado (RN06). Ouvido de forma síncrona, na transação do cancelamento
 * (ADR 0005): se quem o ouve falhar, o cancelamento inteiro é desfeito.
 */
public record PedidoCancelado(UUID pedidoId, UUID empresaId, UUID clienteId) {
}
