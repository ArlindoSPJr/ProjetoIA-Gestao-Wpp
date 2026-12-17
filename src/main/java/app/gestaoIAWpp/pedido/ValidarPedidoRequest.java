package app.gestaoIAWpp.pedido;

import java.math.BigDecimal;

/** Corpo do {@code POST /api/pedidos/{id}/validar}: o frete da entrega; nulo ou ausente na retirada (RN05). */
record ValidarPedidoRequest(BigDecimal frete) {
}
