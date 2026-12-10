package app.gestaoIAWpp.pedido;

import java.util.UUID;

/** Pedido com os nomes das formas escolhidas; {@code endereco} é nulo quando não foi gravado. */
public record PedidoResumo(UUID id, StatusPedido status, String formaEntrega, String formaPagamento,
        Endereco endereco) {
}
