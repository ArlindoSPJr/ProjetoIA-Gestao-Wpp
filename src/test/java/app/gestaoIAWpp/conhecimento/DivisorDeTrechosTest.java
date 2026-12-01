package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DivisorDeTrechosTest {

	private final DivisorDeTrechos divisor = new DivisorDeTrechos();

	private static final String DOIS_TITULOS = "# A\n## B\nconteúdo b\n## C\nconteúdo c";

	private static List<TrechoDividido> esperadoDoisTitulos() {
		return List.of(
				new TrechoDividido(0, "A > B", "Doc > A > B\n\nconteúdo b"),
				new TrechoDividido(1, "A > C", "Doc > A > C\n\nconteúdo c"));
	}

	@Test
	@DisplayName("T25 cada título com conteúdo vira um trecho com o caminho dos ancestrais")
	void deveGerarUmTrechoPorSecao_quandoHaTitulosAninhados() {
		assertThat(divisor.dividir("Doc", DOIS_TITULOS)).isEqualTo(esperadoDoisTitulos());
	}

	@Test
	@DisplayName("T25 fim de linha CRLF divide igual ao LF")
	void deveDividirIgual_quandoOTextoUsaCrLf() {
		assertThat(divisor.dividir("Doc", DOIS_TITULOS.replace("\n", "\r\n"))).isEqualTo(esperadoDoisTitulos());
	}

	@Test
	@DisplayName("T26 texto sem título vira um trecho com seção vazia e só o título do documento no prefixo")
	void deveGerarUmTrechoSemSecao_quandoNaoHaTitulos() {
		assertThat(divisor.dividir("Doc", "só conteúdo\noutra linha"))
				.containsExactly(new TrechoDividido(0, "", "Doc\n\nsó conteúdo\noutra linha"));
	}

	@Test
	@DisplayName("T26 conteúdo antes do primeiro título vira trecho de seção vazia")
	void deveGerarTrechoDeSecaoVazia_quandoHaConteudoAntesDoPrimeiroTitulo() {
		assertThat(divisor.dividir("Doc", "intro\n# A\nconteúdo a")).containsExactly(
				new TrechoDividido(0, "", "Doc\n\nintro"),
				new TrechoDividido(1, "A", "Doc > A\n\nconteúdo a"));
	}

	@Test
	@DisplayName("T27 título sem conteúdo não gera trecho, mas fica no caminho dos filhos")
	void deveIgnorarTituloSemConteudo_quandoTemFilhoComConteudo() {
		assertThat(divisor.dividir("Doc", "# A\n## B\nx"))
				.containsExactly(new TrechoDividido(0, "A > B", "Doc > A > B\n\nx"));
	}

	@Test
	@DisplayName("T27 só um título não gera trecho")
	void deveRetornarVazio_quandoHaApenasUmTitulo() {
		assertThat(divisor.dividir("Doc", "# A")).isEmpty();
	}

	@Test
	@DisplayName("T27 texto em branco não gera trecho")
	void deveRetornarVazio_quandoTextoEmBranco() {
		assertThat(divisor.dividir("Doc", " \n\t\n  ")).isEmpty();
	}

	@Test
	@DisplayName("T28 seção curta ao lado de outra não é juntada")
	void deveManterSecaoCurtaSeparada_quandoHaOutraSecaoAoLado() {
		assertThat(divisor.dividir("Doc", "# A\n0123456789\n# B\n" + "x".repeat(300))).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n0123456789"),
				new TrechoDividido(1, "B", "Doc > B\n\n" + "x".repeat(300)));
	}

	@Test
	@DisplayName("Linha sem espaço depois do # ou com 7 # é conteúdo; 6 # é título")
	void deveTratarComoConteudo_quandoALinhaNaoEhTituloValido() {
		assertThat(divisor.dividir("Doc", "# A\n#Frete\n####### X\n###### F\nfim")).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n#Frete\n####### X"),
				new TrechoDividido(1, "A > F", "Doc > A > F\n\nfim"));
	}

	@Test
	@DisplayName("Voltar a um nível mais alto descarta os títulos mais baixos")
	void deveZerarNiveisMaisBaixos_quandoVoltaAUmNivelMaisAlto() {
		assertThat(divisor.dividir("Doc", "# A\n### C\nc\n## B\nb")).containsExactly(
				new TrechoDividido(0, "A > C", "Doc > A > C\n\nc"),
				new TrechoDividido(1, "A > B", "Doc > A > B\n\nb"));
	}

	@Test
	@DisplayName("Título é aparado dos espaços ao redor")
	void deveAparar_quandoTituloTemEspacosAoRedor() {
		assertThat(divisor.dividir("Doc", "##   Frete   \nrápido")).containsExactly(
				new TrechoDividido(0, "Frete", "Doc > Frete\n\nrápido"));
	}
}
