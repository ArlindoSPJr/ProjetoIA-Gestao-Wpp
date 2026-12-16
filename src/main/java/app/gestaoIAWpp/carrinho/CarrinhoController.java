package app.gestaoIAWpp.carrinho;

import app.gestaoIAWpp.empresa.EmpresaAtual;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * O carrinho de um cliente para o painel (RN04a). A empresa vem de {@link EmpresaAtual}, nunca do cliente HTTP; cliente
 * sem carrinho {@code ABERTO} na empresa, inclusive o de outra empresa, responde igual: carrinho vazio (RN12).
 */
@RestController
@RequestMapping("/api/carrinhos")
class CarrinhoController {

    private final CarrinhoService carrinhos;
    private final EmpresaAtual empresaAtual;

    CarrinhoController(CarrinhoService carrinhos, EmpresaAtual empresaAtual) {
        this.carrinhos = carrinhos;
        this.empresaAtual = empresaAtual;
    }

    @GetMapping
    CarrinhoDoClienteResponse carrinhoDoCliente(@RequestParam UUID clienteId) {
        return CarrinhoDoClienteResponse.de(clienteId, carrinhos.ver(empresaAtual.id(), clienteId));
    }

    /** Parâmetro ausente, vazio ou malformado: mensagem fixa, sem devolver o valor que o cliente mandou. */
    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, String>> clienteIdInvalido() {
        return ResponseEntity.badRequest().body(Map.of("erro", "Id de cliente inválido."));
    }
}
