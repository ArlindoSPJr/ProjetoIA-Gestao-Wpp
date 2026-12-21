package app.gestaoIAWpp.produto;

import java.util.List;

/** Situação do produto no catálogo da gestão (RN13). */
public enum SituacaoProduto {
    INATIVO, ESGOTADO, ESTOQUE_BAIXO, EM_ESTOQUE;

    /**
     * RN13: {@code INATIVO} se o produto está inativo; senão {@code ESGOTADO} se todas as variantes ativas têm estoque
     * 0; senão {@code ESTOQUE_BAIXO} se alguma variante ativa tem de 1 até {@code limite} unidades (limite 0 desliga);
     * senão {@code EM_ESTOQUE}.
     */
    static SituacaoProduto de(Produto produto, int limite) {
        if (!produto.isAtivo()) {
            return INATIVO;
        }
        List<Variante> ativas = CadastroProdutoService.ativas(produto);
        if (ativas.stream().allMatch(v -> v.getQuantidadeEstoque() == 0)) {
            return ESGOTADO;
        }
        boolean baixo = ativas.stream().anyMatch(v -> estoqueBaixo(v, limite));
        return baixo ? ESTOQUE_BAIXO : EM_ESTOQUE;
    }

    /** RN13: variante ativa com de 1 até {@code limite} unidades; limite 0 desliga. */
    static boolean estoqueBaixo(Variante variante, int limite) {
        return variante.isAtivo() && variante.getQuantidadeEstoque() >= 1 && variante.getQuantidadeEstoque() <= limite;
    }
}
