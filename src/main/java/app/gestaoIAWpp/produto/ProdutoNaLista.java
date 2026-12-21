package app.gestaoIAWpp.produto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Linha do catálogo (RN13). {@code variantesAtivas}, {@code unidades} e a faixa de preço contam só as variantes ativas;
 * {@code precoMinimo} e {@code precoMaximo} são nulos sem variante ativa e iguais quando o preço é um só;
 * {@code categoria} é o nome (nulo sem categoria) e {@code opcoes} os nomes das opções na ordem.
 */
public record ProdutoNaLista(UUID id, String nome, String categoria, List<String> opcoes, int variantesAtivas,
        int unidades, BigDecimal precoMinimo, BigDecimal precoMaximo, SituacaoProduto situacao) {
}
