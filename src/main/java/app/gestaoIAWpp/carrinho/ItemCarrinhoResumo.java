package app.gestaoIAWpp.carrinho;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Item do carrinho; {@code nome} é o nome completo da variante (RN10). {@code disponivel} é falso quando a variante saiu de
 * venda depois de entrar no carrinho (RN15): o item continua listado, fora do total.
 */
public record ItemCarrinhoResumo(UUID varianteId, String nome, BigDecimal precoUnitario, int quantidade,
        boolean disponivel) {

    @JsonProperty("subtotal")
    public BigDecimal subtotal() {
        return precoUnitario.multiply(BigDecimal.valueOf(quantidade)).setScale(2);
    }
}
