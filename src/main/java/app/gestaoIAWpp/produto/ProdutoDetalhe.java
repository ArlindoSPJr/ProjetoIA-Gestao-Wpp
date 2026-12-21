package app.gestaoIAWpp.produto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * O produto como o painel o vê (RN10, RN13): {@code versao} é a do banco; {@code unidades} e a faixa de preço contam só
 * as variantes ativas (preço nulo sem variante ativa); {@code categoriaId} e {@code categoria} são nulos sem categoria;
 * {@code variantes} traz todas, ativas e inativas, na ordem das opções.
 */
public record ProdutoDetalhe(UUID id, String nome, String descricao, UUID categoriaId, String categoria, boolean ativo,
        int versao, SituacaoProduto situacao, int unidades, BigDecimal precoMinimo, BigDecimal precoMaximo,
        List<OpcaoDetalhe> opcoes, List<VarianteDetalhe> variantes) {
}
