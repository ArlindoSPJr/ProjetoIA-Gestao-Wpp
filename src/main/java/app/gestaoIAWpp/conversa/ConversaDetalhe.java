package app.gestaoIAWpp.conversa;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Detalhe da conversa no painel. Os dados do chamado vêm do chamado mais recente da conversa (aberto ou atendido):
 * sem chamado, {@code motivos} é vazio e {@code chamadoCriadoEm} e {@code pedidoId} são nulos.
 * {@code ultimaMensagem} é a última de qualquer autor; {@code ultimaMensagemDoCliente}, a última escrita pelo cliente
 * (nula se ele ainda não escreveu).
 */
public record ConversaDetalhe(UUID conversaId, EstadoConversa estado, UUID clienteId, String nome, String telefone,
        UltimaMensagem ultimaMensagem, UUID pedidoId, List<MotivoChamado> motivos, OffsetDateTime chamadoCriadoEm,
        UltimaMensagem ultimaMensagemDoCliente) {
}
