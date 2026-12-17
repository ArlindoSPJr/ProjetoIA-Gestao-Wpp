package app.gestaoIAWpp.conversa;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Detalhe da conversa no painel: só o que o card do quadro não tem. Os dados do chamado vêm do chamado mais recente da
 * conversa (aberto ou atendido); sem chamado, {@code motivos} é vazio e {@code chamadoCriadoEm} e {@code pedidoId} são
 * nulos.
 */
public record ConversaDetalhe(UUID conversaId, EstadoConversa estado, UUID pedidoId, List<MotivoChamado> motivos,
        OffsetDateTime chamadoCriadoEm) {
}
