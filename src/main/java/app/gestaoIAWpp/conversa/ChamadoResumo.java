package app.gestaoIAWpp.conversa;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Chamado aberto visto de fora do módulo; {@code pedidoId} pode ser nulo. */
public record ChamadoResumo(UUID id, UUID conversaId, UUID clienteId, UUID pedidoId, List<MotivoChamado> motivos,
        OffsetDateTime criadoEm) {
}
