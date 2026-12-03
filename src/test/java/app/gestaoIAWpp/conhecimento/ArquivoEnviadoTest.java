package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ArquivoEnviadoTest {

	@Test
	void deveSerIgual_quandoConteudoTemOsMesmosBytes() {
		ArquivoEnviado a = new ArquivoEnviado(new byte[] {1, 2, 3});
		ArquivoEnviado b = new ArquivoEnviado(new byte[] {1, 2, 3});

		assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
	}

	@Test
	void deveSerDiferente_quandoConteudoTemBytesDiferentes() {
		ArquivoEnviado a = new ArquivoEnviado(new byte[] {1, 2, 3});
		ArquivoEnviado b = new ArquivoEnviado(new byte[] {1, 2, 4});

		assertThat(a).isNotEqualTo(b);
	}

	@Test
	void deveSerDiferente_quandoComparadoComOutroTipo() {
		ArquivoEnviado arquivo = new ArquivoEnviado(new byte[] {1, 2, 3});
		Object outro = new Object();

		assertThat(arquivo).isNotEqualTo(outro);
	}

	@Test
	void deveMostrarSoOTamanho_quandoConvertidoParaTexto() {
		assertThat(new ArquivoEnviado(new byte[] {1, 2, 3}).toString()).isEqualTo("ArquivoEnviado[3 bytes]");
	}
}
