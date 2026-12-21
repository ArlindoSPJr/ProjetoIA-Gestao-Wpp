package app.gestaoIAWpp.produto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Uma variante do produto. {@code nome} junta os valores na ordem das opções ({@code "Preta · M"}), ou é o nome do
 * produto se ele não tem opções; {@code valorIds} são os ids desses valores, na mesma ordem; {@code sku} é nulo se não há;
 * {@code estoqueBaixo} vale para variante ativa com de 1 até o limite da empresa (RN13).
 */
public record VarianteDetalhe(UUID id, String sku, String nome, List<UUID> valorIds, BigDecimal preco, int estoque,
        boolean ativo, boolean estoqueBaixo) {
}
