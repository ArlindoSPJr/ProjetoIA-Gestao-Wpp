package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Lista e detalhe de pedidos para o painel (RN04b, RN12, RN13; aba Pedidos RN01-RN03). A empresa vem de
 * {@link EmpresaAtual}, nunca do cliente HTTP; pedido de outra empresa responde igual ao inexistente, sem revelar
 * que existe.
 */
@RestController
@RequestMapping("/api/pedidos")
class PedidoController {

    private static final String MENSAGEM_PAGINA_INVALIDA = "Página inválida.";

    private final PedidoService pedidos;
    private final EmpresaAtual empresaAtual;

    PedidoController(PedidoService pedidos, EmpresaAtual empresaAtual) {
        this.pedidos = pedidos;
        this.empresaAtual = empresaAtual;
    }

    /** RN01: {@code status} ausente ou vazio traz todos; {@code status} inválido ou {@code pagina} negativa ou não numérica é 400. */
    @GetMapping
    ResponseEntity<?> listar(@RequestParam(required = false) StatusPedido status,
            @RequestParam(defaultValue = "0") int pagina) {
        if (pagina < 0) {
            return erro(400, MENSAGEM_PAGINA_INVALIDA);
        }
        return ResponseEntity.ok(pedidos.listar(empresaAtual.id(), status, pagina));
    }

    @GetMapping("/{id}")
    ResponseEntity<?> detalhe(@PathVariable UUID id) {
        return pedidos.detalhe(empresaAtual.id(), id)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> erro(404, "Pedido não encontrado."));
    }

    /** RN04: valida o pedido com o frete do corpo e devolve o pedido atualizado; os erros saem pelos handlers abaixo. */
    @PostMapping("/{id}/validar")
    PedidoDetalhe validar(@PathVariable UUID id, @RequestBody ValidarPedidoRequest corpo) {
        return pedidos.validar(empresaAtual.id(), id, corpo.frete());
    }

    /** RN06, RN08: cancela o pedido e devolve o pedido atualizado; a requisição não tem corpo. Os erros saem pelos handlers abaixo. */
    @PostMapping("/{id}/cancelar")
    PedidoDetalhe cancelar(@PathVariable UUID id) {
        return pedidos.cancelar(empresaAtual.id(), id);
    }

    /** RN07, RN08: conclui o pedido e devolve o pedido atualizado; a requisição não tem corpo. */
    @PostMapping("/{id}/concluir")
    PedidoDetalhe concluir(@PathVariable UUID id) {
        return pedidos.concluir(empresaAtual.id(), id);
    }

    @ExceptionHandler(PedidoNaoEncontradoException.class)
    ResponseEntity<Map<String, String>> pedidoNaoEncontrado(PedidoNaoEncontradoException e) {
        return erro(404, e.getMessage());
    }

    /** O status (RN04, RN08) ou um item fora de venda (RN17) não permitem a ação. */
    @ExceptionHandler({StatusPedidoNaoPermiteException.class, ItensIndisponiveisException.class})
    ResponseEntity<Map<String, String>> acaoNaoPermitida(RuntimeException e) {
        return erro(409, e.getMessage());
    }

    @ExceptionHandler(FreteInvalidoException.class)
    ResponseEntity<Map<String, String>> freteInvalido(FreteInvalidoException e) {
        return erro(400, e.getMessage());
    }

    /** Corpo ausente ou que não é JSON com {@code frete} numérico. Mensagem fixa: não devolve o que o cliente mandou. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> corpoInvalido() {
        return erro(400, "Corpo inválido.");
    }

    /** Mensagem fixa por parâmetro: não devolve o valor que o cliente mandou. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, String>> parametroMalformado(MethodArgumentTypeMismatchException e) {
        String mensagem = switch (e.getName()) {
            case "status" -> "Status inválido.";
            case "pagina" -> MENSAGEM_PAGINA_INVALIDA;
            default -> "Id inválido.";
        };
        return erro(400, mensagem);
    }

    private static ResponseEntity<Map<String, String>> erro(int status, String mensagem) {
        return ResponseEntity.status(status).body(Map.of("erro", mensagem));
    }
}
