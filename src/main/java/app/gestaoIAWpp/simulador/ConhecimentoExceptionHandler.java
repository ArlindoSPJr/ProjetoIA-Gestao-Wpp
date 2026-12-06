package app.gestaoIAWpp.simulador;

import app.gestaoIAWpp.conhecimento.ArquivoGrandeDemaisException;
import app.gestaoIAWpp.conhecimento.DocumentoInvalidoException;
import app.gestaoIAWpp.conhecimento.DocumentoNaoEncontradoException;
import app.gestaoIAWpp.conhecimento.DocumentoNaoLidoException;
import app.gestaoIAWpp.conhecimento.FalhaEmbeddingException;
import app.gestaoIAWpp.conhecimento.ServicoExternoIndisponivelException;
import app.gestaoIAWpp.conhecimento.TipoArquivoNaoSuportadoException;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * Traduz os erros da base de conhecimento para HTTP (RN20). É um advice, e não handler do controller, porque o
 * {@link MaxUploadSizeExceededException} é lançado pelo DispatcherServlet antes de existir um handler; só um advice o
 * alcança. Trata só as exceções da base e o limite de upload: o resto segue com os handlers do controller.
 */
@RestControllerAdvice
class ConhecimentoExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ConhecimentoExceptionHandler.class);

    private static final String MENSAGEM_SERVICO_INDISPONIVEL = "Serviço indisponível no momento. Tente de novo.";

    @ExceptionHandler(DocumentoInvalidoException.class)
    ResponseEntity<Map<String, String>> documentoInvalido(DocumentoInvalidoException e) {
        return erro(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(DocumentoNaoEncontradoException.class)
    ResponseEntity<Map<String, String>> documentoNaoEncontrado(DocumentoNaoEncontradoException e) {
        return erro(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler({ArquivoGrandeDemaisException.class, MaxUploadSizeExceededException.class})
    ResponseEntity<Map<String, String>> arquivoGrandeDemais() {
        return erro(HttpStatus.CONTENT_TOO_LARGE, new ArquivoGrandeDemaisException().getMessage());
    }

    @ExceptionHandler(TipoArquivoNaoSuportadoException.class)
    ResponseEntity<Map<String, String>> tipoNaoSuportado(TipoArquivoNaoSuportadoException e) {
        return erro(HttpStatus.UNSUPPORTED_MEDIA_TYPE, e.getMessage());
    }

    @ExceptionHandler(DocumentoNaoLidoException.class)
    ResponseEntity<Map<String, String>> documentoNaoLido(DocumentoNaoLidoException e) {
        return erro(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    }

    @ExceptionHandler({ServicoExternoIndisponivelException.class, FalhaEmbeddingException.class})
    ResponseEntity<Map<String, String>> servicoIndisponivel(RuntimeException e) {
        log.warn("Serviço externo da base de conhecimento indisponível", e);
        return erro(HttpStatus.SERVICE_UNAVAILABLE, MENSAGEM_SERVICO_INDISPONIVEL);
    }

    private static ResponseEntity<Map<String, String>> erro(HttpStatus status, String mensagem) {
        return ResponseEntity.status(status).body(Map.of("erro", mensagem));
    }
}
