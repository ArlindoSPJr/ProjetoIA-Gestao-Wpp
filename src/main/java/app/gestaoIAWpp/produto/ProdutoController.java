package app.gestaoIAWpp.produto;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Catálogo de produtos do painel (RN12, RN13). A empresa vem de {@link EmpresaAtual}, nunca do cliente HTTP (RN19). As
 * mensagens dos erros de parâmetro são fixas, para não devolver o que o cliente mandou.
 */
@RestController
@RequestMapping("/api/produtos")
class ProdutoController {

    private static final String CATEGORIA_SEM = "sem";

    private final CadastroProdutoService produtos;
    private final EmpresaAtual empresaAtual;

    ProdutoController(CadastroProdutoService produtos, EmpresaAtual empresaAtual) {
        this.produtos = produtos;
        this.empresaAtual = empresaAtual;
    }

    /**
     * RN12: {@code busca}, {@code categoria} (ausente = todas, {@code sem} = sem categoria, ou o id) e {@code situacao}
     * (ausente = todos) são opcionais; {@code situacao} fora do enum, {@code pagina} negativa ou não numérica e
     * {@code categoria} malformada são 400.
     */
    @GetMapping
    ResponseEntity<?> listar(@RequestParam(required = false) String busca,
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) SituacaoProduto situacao,
            @RequestParam(defaultValue = "0") int pagina) {
        if (pagina < 0) {
            return erro(400, "Página inválida.");
        }
        boolean semCategoria = CATEGORIA_SEM.equals(categoria);
        UUID categoriaId = null;
        if (categoria != null && !categoria.isBlank() && !semCategoria) {
            try {
                categoriaId = UUID.fromString(categoria);
            } catch (IllegalArgumentException malformada) {
                return erro(400, "Categoria inválida.");
            }
        }
        FiltroCatalogo filtro = new FiltroCatalogo(busca, categoriaId, semCategoria, situacao);
        return ResponseEntity.ok(produtos.listar(empresaAtual.id(), filtro, pagina));
    }

    @GetMapping("/{id}")
    ProdutoDetalhe detalhar(@PathVariable UUID id) {
        return produtos.detalhar(empresaAtual.id(), id).orElseThrow(ProdutoNaoEncontradoException::new);
    }

    @ExceptionHandler(ProdutoNaoEncontradoException.class)
    ResponseEntity<Map<String, String>> naoEncontrado(ProdutoNaoEncontradoException e) {
        return erro(404, e.getMessage());
    }

    /** Mensagem fixa por parâmetro: não devolve o valor que o cliente mandou. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, String>> parametroMalformado(MethodArgumentTypeMismatchException e) {
        String mensagem = switch (e.getName()) {
            case "situacao" -> "Situação inválida.";
            case "pagina" -> "Página inválida.";
            default -> "Id inválido.";
        };
        return erro(400, mensagem);
    }

    private static ResponseEntity<Map<String, String>> erro(int status, String mensagem) {
        return ResponseEntity.status(status).body(Map.of("erro", mensagem));
    }
}
