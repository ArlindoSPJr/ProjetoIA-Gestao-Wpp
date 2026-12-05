package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DivisorDeTrechosTest {

	private static final int LIMITE = 2000;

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
		assertThat(divisor.dividir("Doc", DOIS_TITULOS, LIMITE)).isEqualTo(esperadoDoisTitulos());
	}

	@Test
	@DisplayName("T25 fim de linha CRLF divide igual ao LF")
	void deveDividirIgual_quandoOTextoUsaCrLf() {
		assertThat(divisor.dividir("Doc", DOIS_TITULOS.replace("\n", "\r\n"), LIMITE)).isEqualTo(esperadoDoisTitulos());
	}

	@Test
	@DisplayName("T26 texto sem título vira um trecho com seção vazia e só o título do documento no prefixo")
	void deveGerarUmTrechoSemSecao_quandoNaoHaTitulos() {
		assertThat(divisor.dividir("Doc", "só conteúdo\noutra linha", LIMITE))
				.containsExactly(new TrechoDividido(0, "", "Doc\n\nsó conteúdo\noutra linha"));
	}

	@Test
	@DisplayName("T26 conteúdo antes do primeiro título vira trecho de seção vazia")
	void deveGerarTrechoDeSecaoVazia_quandoHaConteudoAntesDoPrimeiroTitulo() {
		assertThat(divisor.dividir("Doc", "intro\n# A\nconteúdo a", LIMITE)).containsExactly(
				new TrechoDividido(0, "", "Doc\n\nintro"),
				new TrechoDividido(1, "A", "Doc > A\n\nconteúdo a"));
	}

	@Test
	@DisplayName("T27 título sem conteúdo não gera trecho, mas fica no caminho dos filhos")
	void deveIgnorarTituloSemConteudo_quandoTemFilhoComConteudo() {
		assertThat(divisor.dividir("Doc", "# A\n## B\nx", LIMITE))
				.containsExactly(new TrechoDividido(0, "A > B", "Doc > A > B\n\nx"));
	}

	@Test
	@DisplayName("T27 só um título não gera trecho")
	void deveRetornarVazio_quandoHaApenasUmTitulo() {
		assertThat(divisor.dividir("Doc", "# A", LIMITE)).isEmpty();
	}

	@Test
	@DisplayName("T27 texto em branco não gera trecho")
	void deveRetornarVazio_quandoTextoEmBranco() {
		assertThat(divisor.dividir("Doc", " \n\t\n  ", LIMITE)).isEmpty();
	}

	@Test
	@DisplayName("T28 seção curta ao lado de outra não é juntada")
	void deveManterSecaoCurtaSeparada_quandoHaOutraSecaoAoLado() {
		assertThat(divisor.dividir("Doc", "# A\n0123456789\n# B\n" + "x".repeat(300), LIMITE)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n0123456789"),
				new TrechoDividido(1, "B", "Doc > B\n\n" + "x".repeat(300)));
	}

	@Test
	@DisplayName("Linha sem espaço depois do # ou com 7 # é conteúdo; 6 # é título")
	void deveTratarComoConteudo_quandoALinhaNaoEhTituloValido() {
		assertThat(divisor.dividir("Doc", "# A\n#Frete\n####### X\n###### F\nfim", LIMITE)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n#Frete\n####### X"),
				new TrechoDividido(1, "A > F", "Doc > A > F\n\nfim"));
	}

	@Test
	@DisplayName("Voltar a um nível mais alto descarta os títulos mais baixos")
	void deveZerarNiveisMaisBaixos_quandoVoltaAUmNivelMaisAlto() {
		assertThat(divisor.dividir("Doc", "# A\n### C\nc\n## B\nb", LIMITE)).containsExactly(
				new TrechoDividido(0, "A > C", "Doc > A > C\n\nc"),
				new TrechoDividido(1, "A > B", "Doc > A > B\n\nb"));
	}

	@Test
	@DisplayName("Título é aparado dos espaços ao redor")
	void deveAparar_quandoTituloTemEspacosAoRedor() {
		assertThat(divisor.dividir("Doc", "##   Frete   \nrápido", LIMITE)).containsExactly(
				new TrechoDividido(0, "Frete", "Doc > Frete\n\nrápido"));
	}

	private static String p(char c, int n) {
		return String.valueOf(c).repeat(n);
	}

	private static String tresParagrafosDe900() {
		return "# A\n" + p('a', 900) + "\n\n" + p('b', 900) + "\n\n" + p('c', 900);
	}

	private static List<TrechoDividido> esperadoTresParagrafosDe900() {
		return List.of(
				new TrechoDividido(0, "A", "Doc > A\n\n" + p('a', 900) + "\n\n" + p('b', 900)),
				new TrechoDividido(1, "A", "Doc > A\n\n" + p('c', 900)));
	}

	@Test
	@DisplayName("T29 seção acima do limite é agrupada em trechos sem partir parágrafos")
	void deveGerarDoisTrechos_quandoTresParagrafosDe900ExcedemOLimite() {
		assertThat(divisor.dividir("Doc", tresParagrafosDe900(), LIMITE)).isEqualTo(esperadoTresParagrafosDe900());
	}

	@Test
	@DisplayName("T29 fim de linha CRLF subdivide igual ao LF")
	void deveSubdividirIgual_quandoOTextoUsaCrLf() {
		assertThat(divisor.dividir("Doc", tresParagrafosDe900().replace("\n", "\r\n"), LIMITE))
				.isEqualTo(esperadoTresParagrafosDe900());
	}

	@Test
	@DisplayName("T29 conteúdo com exatamente o limite fica em um trecho")
	void deveManterUmTrecho_quandoConteudoTemExatamenteOLimite() {
		String conteudo = p('a', 9) + "\n\n" + p('b', 9);

		assertThat(divisor.dividir("Doc", "# A\n" + conteudo, 20))
				.containsExactly(new TrechoDividido(0, "A", "Doc > A\n\n" + conteudo));
	}

	@Test
	@DisplayName("T29 conteúdo com o limite mais um é subdividido")
	void deveSubdividir_quandoConteudoTemOLimiteMaisUm() {
		assertThat(divisor.dividir("Doc", "# A\n" + p('a', 9) + "\n\n" + p('b', 10), 20)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n" + p('a', 9)),
				new TrechoDividido(1, "A", "Doc > A\n\n" + p('b', 10)));
	}

	@Test
	@DisplayName("T29 grupo que fecha exatamente no limite é aceito e o próximo parágrafo começa outro")
	void deveFecharOGrupoNoLimiteExato_quandoOProximoParagrafoNaoCabe() {
		String texto = "# A\n" + p('a', 9) + "\n\n" + p('b', 9) + "\n\n" + p('c', 9);

		assertThat(divisor.dividir("Doc", texto, 20)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n" + p('a', 9) + "\n\n" + p('b', 9)),
				new TrechoDividido(1, "A", "Doc > A\n\n" + p('c', 9)));
	}

	@Test
	@DisplayName("T29 grupo mais o próximo parágrafo acima do limite começa um novo grupo")
	void deveComecarNovoGrupo_quandoGrupoMaisParagrafoPassaDoLimite() {
		String texto = "# A\n" + p('a', 9) + "\n\n" + p('b', 10) + "\n\n" + p('c', 5);

		assertThat(divisor.dividir("Doc", texto, 20)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n" + p('a', 9)),
				new TrechoDividido(1, "A", "Doc > A\n\n" + p('b', 10) + "\n\n" + p('c', 5)));
	}

	@Test
	@DisplayName("T29 várias linhas em branco seguidas não geram trecho vazio nem linhas em branco extras")
	void deveIgnorarLinhasEmBrancoRepetidas_quandoSubdivide() {
		String texto = "# A\n" + p('a', 9) + "\n\n\n\n" + p('b', 9) + "\n\n\n\n" + p('c', 9);

		assertThat(divisor.dividir("Doc", texto, 20)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n" + p('a', 9) + "\n\n" + p('b', 9)),
				new TrechoDividido(1, "A", "Doc > A\n\n" + p('c', 9)));
	}

	@Test
	@DisplayName("T29 a ordem dos trechos é sequencial no documento quando uma seção é subdividida")
	void deveManterOrdemSequencialNoDocumento_quandoSecaoSubdivididaVemAntesDeOutra() {
		String texto = "# A\n" + p('a', 9) + "\n\n" + p('b', 10) + "\n# B\ncurta";

		assertThat(divisor.dividir("Doc", texto, 20)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n" + p('a', 9)),
				new TrechoDividido(1, "A", "Doc > A\n\n" + p('b', 10)),
				new TrechoDividido(2, "B", "Doc > B\n\ncurta"));
	}

	@ParameterizedTest
	@ValueSource(ints = {0, -1})
	@DisplayName("O limite de caracteres precisa ser maior que zero")
	void deveLancarExcecao_quandoLimiteMenorQueUm(int limite) {
		assertThatThrownBy(() -> divisor.dividir("Doc", "x", limite))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("O limite de caracteres do trecho deve ser maior que zero.");
	}
}
