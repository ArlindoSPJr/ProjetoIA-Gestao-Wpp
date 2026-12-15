package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Pedidos em lote para o painel (RN04b, RN12, RN13). A empresa vem de {@link EmpresaAtual}, nunca do cliente HTTP;
 * id de outra empresa ou inexistente simplesmente não volta.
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

    @GetMapping
    List<PedidoItemResponse> resumos(@RequestParam(name = "id", required = false) List<UUID> ids) {
        List<UUID> procurados = ids == null ? List.of() : ids;
        return pedidos.resumos(empresaAtual.id(), procurados).stream().map(PedidoItemResponse::de).toList();
    }

    /** Mensagem fixa: não devolve o valor que o cliente mandou. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, String>> idMalformado() {
        return ResponseEntity.badRequest().body(Map.of("erro", "Id inválido."));
    }
}
