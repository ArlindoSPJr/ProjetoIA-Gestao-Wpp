package app.gestaoIAWpp.produto;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Categorias do painel (RN01-RN03). A empresa vem de {@link EmpresaAtual}, nunca do cliente HTTP (RN19); os erros
 * saem pelo {@link ErrosDoCadastro}.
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

    record CategoriaRequest(String nome, String descricao) {
    }
}
