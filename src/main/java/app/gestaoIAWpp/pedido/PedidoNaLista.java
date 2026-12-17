package app.gestaoIAWpp.pedido;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Linha da lista (RN02): {@code cliente} é o nome de exibição; {@code total} é o {@code valor_total} gravado ou,
 * antes da validação, a soma dos itens a preço atual.
 */
public record PedidoNaLista(UUID id, int numero, String cliente, int quantidadeItens, BigDecimal total,
        StatusPedido status, OffsetDateTime criadoEm) {
}
