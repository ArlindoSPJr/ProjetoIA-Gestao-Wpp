package app.gestaoIAWpp.ai.tools.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public record ConsultarBaseConhecimentoResponse(List<TrechoResponse> trechos,
        @JsonInclude(JsonInclude.Include.NON_NULL) String mensagem) {
}
