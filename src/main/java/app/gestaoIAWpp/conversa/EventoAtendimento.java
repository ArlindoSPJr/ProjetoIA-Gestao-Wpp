package app.gestaoIAWpp.conversa;

import java.util.UUID;

/** Aviso para a inbox do atendente; {@code chamadoId} pode ser nulo se não houver chamado aberto. */
public record EventoAtendimento(TipoEventoAtendimento tipo, UUID empresaId, UUID clienteId, UUID chamadoId) {
}
