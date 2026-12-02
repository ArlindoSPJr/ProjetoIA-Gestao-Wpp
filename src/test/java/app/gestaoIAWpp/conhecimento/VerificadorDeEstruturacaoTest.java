package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class VerificadorDeEstruturacaoTest {

	private static final String ORIGINAL = "Aceitamos trocas em até 7 dias.\n\nO frete é por conta do cliente.\n\nFale conosco pelo WhatsApp.";

	private final VerificadorDeEstruturacao verificador = new VerificadorDeEstruturacao();

	@Test
	@DisplayName("T18 só títulos inseridos e espaços extras não alteram o texto")
	void deveAceitar_quandoSoTemTitulosEEspacosExtrasAMais() {
		String estruturado = "# Trocas\n\nAceitamos  trocas em até 7   dias.\n\n## Frete\n\n  O frete é por conta do cliente.  \n\nFale conosco pelo WhatsApp.";

		assertThat(verificador.preservaOTexto(ORIGINAL, estruturado)).isTrue();
	}

	@Test
	@DisplayName("quebra de linha dentro do parágrafo equivale a espaço")
	void deveAceitar_quandoOParagrafoTemVariasLinhas() {
		String original = "Aceitamos trocas\nem até 7 dias.";
		String estruturado = "# Trocas\n\nAceitamos trocas em até 7 dias.";

		assertThat(verificador.preservaOTexto(original, estruturado)).isTrue();
	}

	@Test
	@DisplayName("T19 palavra trocada é recusada")
	void deveRecusar_quandoPalavraTrocada() {
		String estruturado = "# Trocas\n\nAceitamos trocas em até 7 dias.\n\nO frete é por conta do cliente.\n\nFale conosco pelo Telegram.";

		assertThat(verificador.preservaOTexto(ORIGINAL, estruturado)).isFalse();
	}

	@Test
	@DisplayName("T20 parágrafo removido é recusado")
	void deveRecusar_quandoParagrafoRemovido() {
		String estruturado = "# Trocas\n\nAceitamos trocas em até 7 dias.\n\nO frete é por conta do cliente.";

		assertThat(verificador.preservaOTexto(ORIGINAL, estruturado)).isFalse();
	}

	@Test
	@DisplayName("T21 título no meio de um parágrafo, sem linhas em branco em volta, parte o parágrafo e é recusado")
	void deveRecusar_quandoTituloEstaNoMeioDeUmParagrafo() {
		String original = "Aceitamos trocas\nem até 7 dias.";
		String estruturado = "Aceitamos trocas\n## Prazo\nem até 7 dias.";

		assertThat(verificador.preservaOTexto(original, estruturado)).isFalse();
	}

	@Test
	@DisplayName("título entre dois parágrafos, sem linha em branco em volta, é aceito")
	void deveAceitar_quandoTituloSeparaDoisParagrafosSemLinhaEmBranco() {
		assertThat(verificador.preservaOTexto("A\n\nB", "A\n# T\nB")).isTrue();
	}

	@Test
	@DisplayName("T22 ordem trocada é recusada")
	void deveRecusar_quandoOrdemTrocada() {
		String estruturado = "Aceitamos trocas em até 7 dias.\n\n# Contato\n\nFale conosco pelo WhatsApp.\n\nO frete é por conta do cliente.";

		assertThat(verificador.preservaOTexto(ORIGINAL, estruturado)).isFalse();
	}

	@Test
	@DisplayName("saída cercada por bloco de código não é só título e é recusada")
	void deveRecusar_quandoSaidaCercadaPorBlocoDeCodigo() {
		String estruturado = "```markdown\n# Trocas\n\n" + ORIGINAL + "\n```";

		assertThat(verificador.preservaOTexto(ORIGINAL, estruturado)).isFalse();
	}
}
