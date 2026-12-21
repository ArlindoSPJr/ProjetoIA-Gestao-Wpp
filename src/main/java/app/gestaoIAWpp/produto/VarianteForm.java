package app.gestaoIAWpp.produto;

import java.math.BigDecimal;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Uma variante do produto (RN06). {@code valores} traz o texto do valor escolhido em cada opção, na ordem das opções
 * (vazio num produto sem opções); o valor é achado pela forma normalizada. {@code ativo} ausente vale {@code true}.
 * O {@code estoque} só aceita número inteiro no JSON: 20.5 ou "20" dão 400 em vez de virar 20.
 */
public record VarianteForm(String sku, BigDecimal preco,
        @JsonDeserialize(using = InteiroSemCoercao.class) Integer estoque, Boolean ativo, List<String> valores) {
}
