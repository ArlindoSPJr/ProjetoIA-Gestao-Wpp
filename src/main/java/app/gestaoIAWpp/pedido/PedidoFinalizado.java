package app.gestaoIAWpp.pedido;

import java.util.UUID;

/** Evento publicado quando o pedido é finalizado: quem o ouve (ex.: abrir o chamado) não depende do serviço. */
public record PedidoFinalizado(UUID pedidoId, UUID empresaId, UUID clienteId) {
}
