package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.comum.ErroDeNegocio;
import java.util.List;

/** O pedido não pode ser finalizado: lista o que ainda falta, para o cliente completar. */
public class PedidoIncompletoException extends RuntimeException implements ErroDeNegocio {

    private final transient List<String> pendencias;

    public PedidoIncompletoException(List<String> pendencias) {
        super("Para finalizar o pedido, falta: " + String.join(", ", pendencias) + ".");
        this.pendencias = List.copyOf(pendencias);
    }

    public List<String> getPendencias() {
        return pendencias;
    }
}
