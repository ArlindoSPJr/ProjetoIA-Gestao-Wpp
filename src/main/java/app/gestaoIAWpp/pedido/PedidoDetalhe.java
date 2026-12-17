package app.gestaoIAWpp.pedido;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Pedido para o painel (RN03): os campos do {@link PedidoResumo} mais o que o painel mostra. {@code endereco} é nulo
 * na retirada; {@code frete} é nulo até a validação e na retirada; {@code total} é o gravado ou, antes da validação,
 * o {@code subtotalItens}.
 */
public record PedidoDetalhe(UUID id, int numero, StatusPedido status, String formaEntrega, String formaPagamento,
        boolean exigeEndereco, Endereco endereco, String cliente, OffsetDateTime criadoEm, List<ItemPedido> itens,
        int quantidadeItens, BigDecimal subtotalItens, BigDecimal frete, BigDecimal total) {
}
