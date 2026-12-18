package app.gestaoIAWpp.pedido;

import java.util.UUID;

/**
 * Evento publicado quando o pedido é concluído (RN07). Ouvido de forma síncrona, na transação da conclusão
 * (ADR 0005): se quem o ouve falhar, a conclusão inteira é desfeita.
 */
public record PedidoConcluido(UUID pedidoId, UUID empresaId, UUID clienteId) {
}
