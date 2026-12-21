package app.gestaoIAWpp.produto;

import java.util.UUID;

/**
 * Filtros do catálogo da gestão (RN12). {@code busca} nula ou vazia não filtra; categoria: {@code categoriaId} (uma),
 * {@code semCategoria} (os sem categoria) ou nenhum dos dois (todas); {@code situacao} nula traz todas as abas.
 */
public record FiltroCatalogo(String busca, UUID categoriaId, boolean semCategoria, SituacaoProduto situacao) {

    public static FiltroCatalogo todos() {
        return new FiltroCatalogo(null, null, false, null);
    }
}
