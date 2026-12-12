package app.gestaoIAWpp.pedido;

import java.util.UUID;

/** Escolhas do cliente ao finalizar: forma de entrega, endereço (quando a forma exige) e forma de pagamento. */
public record NovoPedido(UUID formaEntregaId, Endereco endereco, UUID formaPagamentoId) {
}
