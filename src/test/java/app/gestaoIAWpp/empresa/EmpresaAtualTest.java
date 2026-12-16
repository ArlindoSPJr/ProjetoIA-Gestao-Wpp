package app.gestaoIAWpp.empresa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class EmpresaAtualTest {

	private static final String NUMERO = "simulador-loja-demo";

	private final NumeroWhatsappService numeros = mock(NumeroWhatsappService.class);
	private final EmpresaAtual empresaAtual = new EmpresaAtual(NUMERO, numeros);

	@Test
	void deveDevolverEmpresaDoNumeroConfigurado_quandoIdChamado() {
		UUID empresa = UUID.randomUUID();
		when(numeros.empresaDoNumero(NUMERO)).thenReturn(empresa);

		assertThat(empresaAtual.id()).isEqualTo(empresa);

		verify(numeros).empresaDoNumero(NUMERO);
	}

	@Test
	void devePropagarNumeroNaoCadastrado_quandoNumeroInexistente() {
		when(numeros.empresaDoNumero(NUMERO)).thenThrow(new NumeroNaoCadastradoException());

		assertThatThrownBy(empresaAtual::id).isInstanceOf(NumeroNaoCadastradoException.class);
	}
}
