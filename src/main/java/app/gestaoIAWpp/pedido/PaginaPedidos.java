package app.gestaoIAWpp.pedido;

import java.util.List;

/** Uma página da lista de pedidos: {@code pagina} começa em 0; {@code totalPedidos} conta todos do filtro (RN01). */
public record PaginaPedidos(List<PedidoNaLista> pedidos, int pagina, long totalPedidos) {
}
