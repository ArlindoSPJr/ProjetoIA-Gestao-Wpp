package app.gestaoIAWpp.pedido;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ValidadorDeEnderecoTest {

	private static Endereco endereco(String cep, String logradouro, String numero, String complemento, String bairro,
			String cidade, String uf) {
		return new Endereco(cep, logradouro, numero, complemento, bairro, cidade, uf);
	}

	private static Endereco valido() {
		return endereco("01310-100", "Avenida Paulista", "1000", null, "Bela Vista", "Sao Paulo", "SP");
	}

	private static List<String> pendenciasDe(Endereco endereco) {
		return ValidadorDeEndereco.pendencias(ValidadorDeEndereco.normalizar(endereco));
	}

	@Test
	@DisplayName("T10 endereco valido nao tem pendencia")
	void deveDevolverListaVazia_quandoEnderecoValido() {
		assertThat(pendenciasDe(valido())).isEmpty();
	}

	@ParameterizedTest(name = "CEP \"{0}\" -> CEP inválido")
	@ValueSource(strings = { "0131010", "013101000", "ABCDEFGH" })
	@NullAndEmptySource
	@DisplayName("T10 CEP fora do limite de 8 digitos e invalido")
	void deveApontarCepInvalido_quandoCepNaoTemOitoDigitos(String cep) {
		Endereco endereco = endereco(cep, "Avenida Paulista", "1000", null, "Bela Vista", "Sao Paulo", "SP");

		assertThat(pendenciasDe(endereco)).containsExactly("CEP inválido");
	}

	@ParameterizedTest(name = "CEP \"{0}\" vira 01310100")
	@ValueSource(strings = { "01310100", "01310-100", " 01310-100 " })
	@DisplayName("T10 CEP com mascara ou espacos e aceito e gravado so com digitos")
	void deveAceitarCepEGuardarSoDigitos_quandoCepTemOitoDigitosComMascaraOuEspacos(String cep) {
		Endereco normalizado = ValidadorDeEndereco
				.normalizar(endereco(cep, "Avenida Paulista", "1000", null, "Bela Vista", "Sao Paulo", "SP"));

		assertThat(normalizado.cep()).isEqualTo("01310100");
		assertThat(ValidadorDeEndereco.pendencias(normalizado)).isEmpty();
	}

	@Test
	@DisplayName("T10 CEP nulo continua nulo na normalizacao")
	void deveManterCepNulo_quandoNormalizaEnderecoSemCep() {
		Endereco normalizado = ValidadorDeEndereco
				.normalizar(endereco(null, "Avenida Paulista", "1000", null, "Bela Vista", "Sao Paulo", "SP"));

		assertThat(normalizado.cep()).isNull();
	}

	@ParameterizedTest(name = "UF \"{0}\" -> UF inválida")
	@ValueSource(strings = { "XX", "S", "SPP", "  " })
	@NullAndEmptySource
	@DisplayName("T11 UF fora das 27 siglas e invalida")
	void deveApontarUfInvalida_quandoUfNaoEUmaSigla(String uf) {
		Endereco endereco = endereco("01310-100", "Avenida Paulista", "1000", null, "Bela Vista", "Sao Paulo", uf);

		assertThat(pendenciasDe(endereco)).containsExactly("UF inválida");
	}

	@ParameterizedTest(name = "UF \"{0}\" vira SP")
	@ValueSource(strings = { "SP", "sp", " sp ", "Sp" })
	@DisplayName("T11 UF em minusculas ou com espacos e aceita e gravada em maiusculas")
	void deveAceitarUfEGuardarEmMaiusculas_quandoUfTemMinusculasOuEspacos(String uf) {
		Endereco normalizado = ValidadorDeEndereco
				.normalizar(endereco("01310-100", "Avenida Paulista", "1000", null, "Bela Vista", "Sao Paulo", uf));

		assertThat(normalizado.uf()).isEqualTo("SP");
		assertThat(ValidadorDeEndereco.pendencias(normalizado)).isEmpty();
	}

	@ParameterizedTest(name = "sigla {0} e aceita")
	@ValueSource(strings = { "AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO", "MA", "MT", "MS", "MG", "PA", "PB",
			"PR", "PE", "PI", "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO" })
	@DisplayName("T11 as 27 siglas de UF sao aceitas")
	void deveAceitarUf_quandoEUmaDasVinteESeteSiglas(String uf) {
		Endereco endereco = endereco("01310-100", "Avenida Paulista", "1000", null, "Bela Vista", "Sao Paulo", uf);

		assertThat(pendenciasDe(endereco)).isEmpty();
	}

	@ParameterizedTest(name = "{0} em branco -> {0}")
	@CsvSource({ "logradouro", "número", "bairro", "cidade" })
	@DisplayName("T12 campo obrigatorio em branco gera so a pendencia com o nome do campo")
	void deveApontarSoOCampo_quandoCampoObrigatorioEstaEmBranco(String campo) {
		assertThat(pendenciasDe(comCampo(campo, "   "))).containsExactly(campo);
	}

	@ParameterizedTest(name = "{0} nulo -> {0}")
	@CsvSource({ "logradouro", "número", "bairro", "cidade" })
	@DisplayName("T12 campo obrigatorio nulo gera so a pendencia com o nome do campo")
	void deveApontarSoOCampo_quandoCampoObrigatorioEhNulo(String campo) {
		assertThat(pendenciasDe(comCampo(campo, null))).containsExactly(campo);
	}

	@Test
	@DisplayName("T12 tudo nulo gera as seis pendencias na ordem")
	void deveListarAsSeisPendenciasNaOrdem_quandoTodosOsCamposSaoNulos() {
		Endereco vazio = endereco(null, null, null, null, null, null, null);

		assertThat(pendenciasDe(vazio)).containsExactly("CEP inválido", "logradouro", "número", "bairro", "cidade",
				"UF inválida");
	}

	@Test
	@DisplayName("T13 complemento em branco e aceito e normalizado para nulo")
	void deveNormalizarComplementoParaNulo_quandoComplementoEstaEmBranco() {
		Endereco normalizado = ValidadorDeEndereco.normalizar(
				endereco("01310-100", "Avenida Paulista", "1000", "  ", "Bela Vista", "Sao Paulo", "SP"));

		assertThat(normalizado.complemento()).isNull();
		assertThat(ValidadorDeEndereco.pendencias(normalizado)).isEmpty();
	}

	@Test
	@DisplayName("T13 complemento preenchido perde so os espacos das pontas")
	void deveApararComplemento_quandoComplementoTemEspacosNasPontas() {
		Endereco normalizado = ValidadorDeEndereco.normalizar(
				endereco("01310-100", "Avenida Paulista", "1000", " ap 12 ", "Bela Vista", "Sao Paulo", "SP"));

		assertThat(normalizado.complemento()).isEqualTo("ap 12");
	}

	@Test
	@DisplayName("T13 complemento nulo continua nulo")
	void deveManterComplementoNulo_quandoComplementoEhNulo() {
		assertThat(ValidadorDeEndereco.normalizar(valido()).complemento()).isNull();
	}

	@Test
	@DisplayName("normalizar apara os campos de texto obrigatorios")
	void deveAparCamposObrigatorios_quandoTemEspacosNasPontas() {
		Endereco normalizado = ValidadorDeEndereco
				.normalizar(endereco("01310-100", " Avenida Paulista ", " 1000 ", null, " Bela Vista ", " Sao Paulo ", "SP"));

		assertThat(normalizado.logradouro()).isEqualTo("Avenida Paulista");
		assertThat(normalizado.numero()).isEqualTo("1000");
		assertThat(normalizado.bairro()).isEqualTo("Bela Vista");
		assertThat(normalizado.cidade()).isEqualTo("Sao Paulo");
	}

	@Test
	@DisplayName("normalizar de endereco nulo devolve nulo")
	void deveDevolverNulo_quandoNormalizaEnderecoNulo() {
		assertThat(ValidadorDeEndereco.normalizar(null)).isNull();
	}

	private static Endereco comCampo(String campo, String valor) {
		return switch (campo) {
			case "logradouro" -> endereco("01310-100", valor, "1000", null, "Bela Vista", "Sao Paulo", "SP");
			case "número" -> endereco("01310-100", "Avenida Paulista", valor, null, "Bela Vista", "Sao Paulo", "SP");
			case "bairro" -> endereco("01310-100", "Avenida Paulista", "1000", null, valor, "Sao Paulo", "SP");
			default -> endereco("01310-100", "Avenida Paulista", "1000", null, "Bela Vista", valor, "SP");
		};
	}
}
