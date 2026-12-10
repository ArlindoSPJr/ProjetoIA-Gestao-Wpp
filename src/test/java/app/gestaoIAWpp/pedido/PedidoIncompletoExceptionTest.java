package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PedidoIncompletoExceptionTest {

	@Test
	void deveListarAsPendenciasNaMensagem_quandoFaltaMaisDeUmaCoisa() {
		PedidoIncompletoException excecao = new PedidoIncompletoException(List.of("forma de entrega", "forma de pagamento"));

		assertThat(excecao).hasMessage("Para finalizar o pedido, falta: forma de entrega, forma de pagamento.");
		assertThat(excecao.getPendencias()).containsExactly("forma de entrega", "forma de pagamento");
	}
}
