package app.gestaoIAWpp.produto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Uma variante do produto (RN06). {@code valores} traz o texto do valor escolhido em cada opção, na ordem das opções
 * (vazio num produto sem opções); o valor é achado pela forma normalizada. {@code ativo} ausente vale {@code true}.
 * O {@code estoque} é inteiro: o Jackson recusa 20.5 (400), pela configuração {@code accept-float-as-int: false}.
 */
public record VarianteForm(String sku, BigDecimal preco,
        Integer estoque, Boolean ativo, List<String> valores) {
}
