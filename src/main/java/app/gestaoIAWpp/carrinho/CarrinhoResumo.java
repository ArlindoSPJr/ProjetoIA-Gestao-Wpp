package app.gestaoIAWpp.carrinho;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

/** {@code total} soma só os itens disponíveis (RN15). */
public record CarrinhoResumo(List<ItemCarrinhoResumo> itens, BigDecimal total) {

    /** A soma dos subtotais dos itens recebidos, com 2 casas. */
    public static BigDecimal soma(Stream<ItemCarrinhoResumo> itens) {
        return itens.map(ItemCarrinhoResumo::subtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2);
    }
}
