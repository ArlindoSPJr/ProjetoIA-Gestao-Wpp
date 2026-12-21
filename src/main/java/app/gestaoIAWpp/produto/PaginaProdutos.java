package app.gestaoIAWpp.produto;

import java.util.List;

/** Uma página do catálogo: {@code pagina} começa em 0; {@code totalProdutos} conta todos os do filtro (RN12). */
public record PaginaProdutos(List<ProdutoNaLista> produtos, int pagina, long totalProdutos) {
}
