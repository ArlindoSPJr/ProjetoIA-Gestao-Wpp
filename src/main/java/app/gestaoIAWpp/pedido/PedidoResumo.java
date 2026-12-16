package app.gestaoIAWpp.pedido;

import java.util.UUID;

/**
 * Pedido com os nomes das formas escolhidas; {@code numero} é o número sequencial da empresa (RN11) e
 * {@code endereco} é nulo quando não foi gravado e sempre nulo no resumo em lote
 * ({@code PedidoService.resumos}), que não o carrega.
 */
public record PedidoResumo(UUID id, int numero, StatusPedido status, String formaEntrega, String formaPagamento,
        Endereco endereco) {
}
