package app.gestaoIAWpp.pedido;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Item do pedido; {@code nome} é o nome completo da variante e o preço é o atual (D03). {@code disponivel} é falso quando a
 * variante saiu de venda (RN17).
 */
public record ItemPedido(UUID varianteId, String nome, BigDecimal precoUnitario, int quantidade, BigDecimal subtotal,
        boolean disponivel) {
}
