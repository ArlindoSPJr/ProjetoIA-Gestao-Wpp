package app.gestaoIAWpp.produto;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Traduz os erros do cadastro do catálogo (categorias, e adiante produtos) em {@code {"erro": ...}} com o status certo
 * (D17, RN19). Vale só para os controllers deste módulo. As mensagens dos erros de negócio já são as que o painel mostra;
 * as de corpo e id malformados são fixas, para não devolver o que o cliente mandou.
 */
@RestControllerAdvice(basePackageClasses = ErrosDoCadastro.class)
class ErrosDoCadastro {

    @ExceptionHandler(CategoriaNaoEncontradaException.class)
    ResponseEntity<Map<String, String>> naoEncontrada(CategoriaNaoEncontradaException e) {
        return erro(404, e.getMessage());
    }

    @ExceptionHandler(CadastroInvalidoException.class)
    ResponseEntity<Map<String, String>> invalido(CadastroInvalidoException e) {
        return erro(400, e.getMessage());
    }

    @ExceptionHandler(ConflitoNoCadastroException.class)
    ResponseEntity<Map<String, String>> conflito(ConflitoNoCadastroException e) {
        return erro(409, e.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> corpoInvalido() {
        return erro(400, "Corpo inválido.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, String>> idMalformado() {
        return erro(400, "Id inválido.");
    }

    private static ResponseEntity<Map<String, String>> erro(int status, String mensagem) {
        return ResponseEntity.status(status).body(Map.of("erro", mensagem));
    }
}
