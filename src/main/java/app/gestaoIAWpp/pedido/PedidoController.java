package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Pedido por id para o painel (RN04b, RN12, RN13). A empresa vem de {@link EmpresaAtual}, nunca do cliente HTTP;
 * pedido de outra empresa responde igual ao inexistente, sem revelar que existe.
 */
@RestController
@RequestMapping("/api/pedidos")
class PedidoController {

    private final PedidoService pedidos;
    private final EmpresaAtual empresaAtual;

    PedidoController(PedidoService pedidos, EmpresaAtual empresaAtual) {
        this.pedidos = pedidos;
        this.empresaAtual = empresaAtual;
    }

    @GetMapping("/{id}")
    ResponseEntity<?> resumo(@PathVariable UUID id) {
        return pedidos.resumo(empresaAtual.id(), id)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(404).body(Map.of("erro", "Pedido não encontrado.")));
    }

    /** Mensagem fixa: não devolve o valor que o cliente mandou. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, String>> idMalformado() {
        return ResponseEntity.badRequest().body(Map.of("erro", "Id inválido."));
    }
}
