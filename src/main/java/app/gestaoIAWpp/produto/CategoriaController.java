package app.gestaoIAWpp.produto;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Categorias do painel (RN01-RN03). A empresa vem de {@link EmpresaAtual}, nunca do cliente HTTP (RN19). As mensagens
 * dos erros de negócio já são as que o painel mostra (D17); as de corpo e id malformados são fixas, para não devolver
 * o que o cliente mandou.
 */
@RestController
@RequestMapping("/api/categorias")
class CategoriaController {

    private final CategoriaService categorias;
    private final EmpresaAtual empresaAtual;

    CategoriaController(CategoriaService categorias, EmpresaAtual empresaAtual) {
        this.categorias = categorias;
        this.empresaAtual = empresaAtual;
    }

    @GetMapping
    List<CategoriaResumo> listar() {
        return categorias.listar(empresaAtual.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CategoriaResumo criar(@RequestBody CategoriaRequest corpo) {
        return categorias.criar(empresaAtual.id(), corpo.nome(), corpo.descricao());
    }

    @PutMapping("/{id}")
    CategoriaResumo editar(@PathVariable UUID id, @RequestBody CategoriaRequest corpo) {
        return categorias.editar(empresaAtual.id(), id, corpo.nome(), corpo.descricao());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void apagar(@PathVariable UUID id) {
        categorias.apagar(empresaAtual.id(), id);
    }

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

    record CategoriaRequest(String nome, String descricao) {
    }
}
