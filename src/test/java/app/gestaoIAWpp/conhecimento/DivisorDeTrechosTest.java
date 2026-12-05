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

	private static String tabela(int linhas, int colunas) {
		return ("| " + p('x', colunas) + " |\n").repeat(linhas).strip();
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

	@Test
	@DisplayName("T29 conteúdo com exatamente o limite e separador não canônico fica intacto em um trecho")
	void deveManterTextoOriginal_quandoConteudoTemExatamenteOLimiteComSeparadorNaoCanonico() {
		String conteudo = p('a', 9) + "\n\n\n" + p('b', 8);

		assertThat(divisor.dividir("Doc", "# A\n" + conteudo, 20))
				.containsExactly(new TrechoDividido(0, "A", "Doc > A\n\n" + conteudo));
	}

	@Test
	@DisplayName("O limite de um caractere é aceito")
	void deveAceitarLimiteDeUmCaractere() {
		assertThat(divisor.dividir("Doc", "# A\nx", 1))
				.containsExactly(new TrechoDividido(0, "A", "Doc > A\n\nx"));
	}

	@Test
	@DisplayName("T30 tabela acima do limite fica inteira em um trecho")
	void deveGerarUmTrechoInteiro_quandoTabelaTem2500Caracteres() {
		String tabela = tabela(25, 96);

		assertThat(tabela).hasSize(2524);
		assertThat(divisor.dividir("Doc", "# A\n" + tabela, LIMITE))
				.containsExactly(new TrechoDividido(0, "A", "Doc > A\n\n" + tabela));
	}

	@Test
	@DisplayName("T30 tabela acima do limite entre parágrafos fica em um trecho só dela")
	void deveManterTabelaInteiraEmSeuProprioTrecho_quandoEstaEntreParagrafos() {
		String tabela = tabela(25, 96);
		String texto = "# A\n" + p('a', 1500) + "\n\n" + tabela + "\n\n" + p('b', 1500);

		assertThat(divisor.dividir("Doc", texto, LIMITE)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n" + p('a', 1500)),
				new TrechoDividido(1, "A", "Doc > A\n\n" + tabela),
				new TrechoDividido(2, "A", "Doc > A\n\n" + p('b', 1500)));
	}

	@Test
	@DisplayName("T30 tabela colada no parágrafo, sem linha em branco, é bloco separado")
	void deveSepararTabelaDoParagrafo_quandoNaoHaLinhaEmBrancoEntreEles() {
		String texto = "# A\ntexto antes\n| a |\n| b |\ntexto depois";

		assertThat(divisor.dividir("Doc", texto, 30)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\ntexto antes\n\n| a |\n| b |"),
				new TrechoDividido(1, "A", "Doc > A\n\ntexto depois"));
	}

	private static String frase(int tamanho) {
		return p('x', tamanho - 1) + ".";
	}

	private static String paragrafoDe3000() {
		return (frase(100) + " ").repeat(29) + frase(71);
	}

	@Test
	@DisplayName("T31 parágrafo único acima do limite é cortado em fim de frase")
	void deveCortarEmFimDeFrase_quandoParagrafoUnicoPassaDoLimite() {
		String paragrafo = paragrafoDe3000();

		List<TrechoDividido> trechos = divisor.dividir("Doc", "# A\n" + paragrafo, LIMITE);

		assertThat(paragrafo).hasSize(3000);
		assertThat(trechos).hasSize(2).allSatisfy(t -> {
			assertThat(t.secao()).isEqualTo("A");
			assertThat(t.texto()).startsWith("Doc > A\n\n").endsWith(".");
		});
		assertThat(trechos).extracting(t -> t.texto().substring("Doc > A\n\n".length()))
				.allSatisfy(peca -> assertThat(peca.length()).isLessThanOrEqualTo(LIMITE))
				.satisfies(pecas -> assertThat(String.join(" ", pecas)).isEqualTo(paragrafo));
	}

	@Test
	@DisplayName("T31 parágrafo sem fim de frase é cortado exatamente no limite")
	void deveCortarNoLimite_quandoNaoHaFimDeFraseDentroDoLimite() {
		assertThat(divisor.dividir("Doc", "# A\n" + p('x', 3000), LIMITE)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n" + p('x', 2000)),
				new TrechoDividido(1, "A", "Doc > A\n\n" + p('x', 1000)));
	}

	@ParameterizedTest
	@ValueSource(strings = {".", "?", "!"})
	@DisplayName("T31 ponto, interrogação e exclamação seguidos de espaço são fim de frase")
	void deveCortarDepoisDaPontuacao_quandoEFimDeFrase(String pontuacao) {
		assertThat(divisor.dividir("Doc", "# A\nabcdefgh" + pontuacao + " ijklmnop", 10)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\nabcdefgh" + pontuacao),
				new TrechoDividido(1, "A", "Doc > A\n\nijklmnop"));
	}

	@Test
	@DisplayName("T31 peça com exatamente o limite é aceita quando o fim de frase está na última posição")
	void deveAceitarPecaDoTamanhoDoLimite_quandoFimDeFraseEstaNaUltimaPosicao() {
		assertThat(divisor.dividir("Doc", "# A\nabc. efgh. jklmno", 10)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\nabc. efgh."),
				new TrechoDividido(1, "A", "Doc > A\n\njklmno"));
	}

	@Test
	@DisplayName("T31 fim de frase na segunda posição do parágrafo é aceito")
	void deveCortarNaPrimeiraPosicao_quandoOParagrafoComecaPorFimDeFrase() {
		assertThat(divisor.dividir("Doc", "# A\n. bbbbbbbb", 5)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n."),
				new TrechoDividido(1, "A", "Doc > A\n\nbbbbb"),
				new TrechoDividido(2, "A", "Doc > A\n\nbbb"));
	}

	@Test
	@DisplayName("T31 fim de frase uma posição além do limite não é usado")
	void deveCortarNoLimite_quandoOFimDeFraseFicaUmaPosicaoAlemDoLimite() {
		assertThat(divisor.dividir("Doc", "# A\nabcdefghij. klm", 10)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\nabcdefghij"),
				new TrechoDividido(1, "A", "Doc > A\n\n. klm"));
	}

	@Test
	@DisplayName("T31 pontuação sem espaço seguinte não é fim de frase")
	void deveIgnorarPontoSemEspacoSeguinte() {
		assertThat(divisor.dividir("Doc", "# A\na.b.c.d.e.f.g.h", 5)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\na.b.c"),
				new TrechoDividido(1, "A", "Doc > A\n\n.d.e."),
				new TrechoDividido(2, "A", "Doc > A\n\nf.g.h"));
	}

	@Test
	@DisplayName("T31 corte no limite apara o espaço no fim da peça")
	void deveAparar_quandoOCorteNoLimiteTerminaEmEspaco() {
		assertThat(divisor.dividir("Doc", "# A\naaaaa bbbbb", 6)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\naaaaa"),
				new TrechoDividido(1, "A", "Doc > A\n\nbbbbb"));
	}

	@Test
	@DisplayName("T31 a sobra curta do parágrafo cortado é agrupada com o próximo parágrafo")
	void deveJuntarSobraDoParagrafoLongoComOProximo_quandoCabe() {
		String texto = "# A\n" + p('a', 19) + ". " + p('b', 9) + ".\n\ncc";

		assertThat(divisor.dividir("Doc", texto, 30)).containsExactly(
				new TrechoDividido(0, "A", "Doc > A\n\n" + p('a', 19) + "."),
				new TrechoDividido(1, "A", "Doc > A\n\n" + p('b', 9) + ".\n\ncc"));
	}

	@Test
	@DisplayName("T31 tabela acima do limite não é cortada quando um parágrafo longo da mesma seção é")
	void deveManterTabelaInteira_quandoParagrafoLongoDaMesmaSecaoECortado() {
		String tabela = tabela(25, 96);
		String texto = "# A\n" + paragrafoDe3000() + "\n\n" + tabela;

		List<TrechoDividido> trechos = divisor.dividir("Doc", texto, LIMITE);

		assertThat(trechos).hasSize(3);
		assertThat(trechos.get(2)).isEqualTo(new TrechoDividido(2, "A", "Doc > A\n\n" + tabela));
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
