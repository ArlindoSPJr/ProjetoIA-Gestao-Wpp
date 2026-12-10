package app.gestaoIAWpp.pedido;

import java.util.UUID;

/** Forma de entrega ativa da empresa; {@code exigeEndereco} diz se o pedido precisa de endereço. */
public record FormaEntregaResumo(UUID id, String nome, boolean exigeEndereco) {
}
