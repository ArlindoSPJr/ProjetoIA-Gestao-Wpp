package app.gestaoIAWpp.carrinho;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * O carrinho de um cliente como o painel o consome (RN04a). A soma das quantidades fica aqui, e não no
 * {@link CarrinhoResumo}, porque este também é o JSON devolvido ao modelo pelas tools.
 */
public record CarrinhoDoClienteResponse(UUID clienteId, int quantidadeItens, BigDecimal total,
        List<ItemCarrinhoResumo> itens) {

    static CarrinhoDoClienteResponse de(UUID clienteId, CarrinhoResumo resumo) {
        int quantidade = resumo.itens().stream().mapToInt(ItemCarrinhoResumo::quantidade).sum();
        return new CarrinhoDoClienteResponse(clienteId, quantidade, resumo.total(), resumo.itens());
    }
}
