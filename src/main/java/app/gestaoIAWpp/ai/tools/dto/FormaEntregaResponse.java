package app.gestaoIAWpp.ai.tools.dto;

import java.util.UUID;

public record FormaEntregaResponse(UUID id, String nome, boolean exigeEndereco) {
}
