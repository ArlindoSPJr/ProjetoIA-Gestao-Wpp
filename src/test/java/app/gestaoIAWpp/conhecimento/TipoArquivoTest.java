package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TipoArquivoTest {

	private static byte[] bytes(int... valores) {
		byte[] resultado = new byte[valores.length];
		for (int i = 0; i < valores.length; i++) {
			resultado[i] = (byte) valores[i];
		}
		return resultado;
	}

	@Test
	@DisplayName("T01 assinatura %PDF- é PDF")
	void deveDetectarPdf_quandoComecaComAssinaturaPdf() {
		byte[] pdf = "%PDF-1.7 resto do arquivo".getBytes(StandardCharsets.US_ASCII);

		assertThat(TipoArquivo.detectar(pdf)).contains(TipoArquivo.PDF);
		assertThat(TipoArquivo.PDF.tipoMime()).isEqualTo("application/pdf");
	}

	@Test
	@DisplayName("T02 assinatura de 8 bytes do PNG é PNG")
	void deveDetectarPng_quandoComecaComAssinaturaPng() {
		byte[] png = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x01);

		assertThat(TipoArquivo.detectar(png)).contains(TipoArquivo.PNG);
		assertThat(TipoArquivo.PNG.tipoMime()).isEqualTo("image/png");
	}

	@Test
	@DisplayName("T03 assinatura FF D8 FF é JPEG")
	void deveDetectarJpeg_quandoComecaComAssinaturaJpeg() {
		byte[] jpeg = bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00);

		assertThat(TipoArquivo.detectar(jpeg)).contains(TipoArquivo.JPEG);
		assertThat(TipoArquivo.JPEG.tipoMime()).isEqualTo("image/jpeg");
	}

	@Test
	@DisplayName("T04 assinatura desconhecida (GIF) não é suportada")
	void deveDevolverVazio_quandoAAssinaturaNaoEConhecida() {
		byte[] gif = "GIF89a....".getBytes(StandardCharsets.US_ASCII);

		assertThat(TipoArquivo.detectar(gif)).isEmpty();
	}

	@Test
	@DisplayName("arquivo mais curto que a assinatura devolve vazio sem lançar exceção")
	void deveDevolverVazio_quandoOArquivoECurtoDemais() {
		assertThat(TipoArquivo.detectar(bytes(0x89))).isEmpty();
	}

	@Test
	@DisplayName("arquivo com exatamente os bytes da assinatura é reconhecido")
	void deveDetectarPdf_quandoOArquivoTemSoOsBytesDaAssinatura() {
		byte[] soAssinatura = "%PDF-".getBytes(StandardCharsets.US_ASCII);

		assertThat(TipoArquivo.detectar(soAssinatura)).contains(TipoArquivo.PDF);
	}

	@Test
	@DisplayName("assinatura que só difere no último byte não é reconhecida")
	void deveDevolverVazio_quandoAAssinaturaDifereSoNoUltimoByte() {
		byte[] quaseJpeg = bytes(0xFF, 0xD8, 0x00);

		assertThat(TipoArquivo.detectar(quaseJpeg)).isEmpty();
	}
}
