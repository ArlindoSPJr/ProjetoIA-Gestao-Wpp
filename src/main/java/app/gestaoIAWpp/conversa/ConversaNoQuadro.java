package app.gestaoIAWpp.conversa;

import java.util.UUID;

/**
 * Cartão da conversa no quadro. {@code ultimaMensagem} é nula quando a conversa ainda não tem mensagem e
 * {@code pedidoId} é o do chamado mais recente da conversa (nulo se não há chamado ou ele não tem pedido).
 */
public record ConversaNoQuadro(UUID conversaId, EstadoConversa estado, UUID clienteId, String nome, String telefone,
        UltimaMensagem ultimaMensagem, UUID pedidoId) {
}
