package app.gestaoIAWpp.conhecimento;

import java.time.Instant;
import java.util.UUID;

/** Um documento cadastrado, sem o texto (o que a tela de listagem precisa). */
public record DocumentoResumo(UUID id, String titulo, OrigemDocumento origem, Instant criadoEm) {
}
