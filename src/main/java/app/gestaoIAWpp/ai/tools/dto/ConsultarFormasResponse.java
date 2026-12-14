package app.gestaoIAWpp.ai.tools.dto;

import java.util.List;

public record ConsultarFormasResponse(List<FormaEntregaResponse> entregas, List<FormaPagamentoResponse> pagamentos) {
}
