package app.gestaoIAWpp.conhecimento;

import java.time.Duration;

/** Fixture dos testes do módulo conhecimento. */
public final class ConhecimentoTeste {

	public static final String CHAVE = "chave-secreta-de-teste";
	public static final String URL_VOYAGE = "http://voyage.test/v1";

	private ConhecimentoTeste() {
	}

	/** As propriedades com os valores padrão, apontando a Voyage para uma URL falsa e com uma chave de teste. */
	public static ConhecimentoProperties propriedades() {
		return propriedades(2, Duration.ofMillis(200));
	}

	/** As propriedades padrão trocando só o número de retentativas e a espera inicial. */
	public static ConhecimentoProperties propriedades(int retentativas, Duration esperaInicial) {
		return propriedades(URL_VOYAGE, retentativas, Duration.ofSeconds(10), esperaInicial);
	}

	/** As propriedades padrão trocando a URL base, as retentativas e o timeout de leitura (espera inicial de 1 ms). */
	public static ConhecimentoProperties propriedades(String url, int retentativas, Duration timeoutLeitura) {
		return propriedades(url, retentativas, timeoutLeitura, Duration.ofMillis(1));
	}

	private static ConhecimentoProperties propriedades(String url, int retentativas, Duration timeoutLeitura,
			Duration esperaInicial) {
		return new ConhecimentoProperties(
				new ConhecimentoProperties.Extracao("claude-haiku-5-5", 8192),
				new ConhecimentoProperties.Trecho(2000),
				new ConhecimentoProperties.Busca(4, 20, 60, 0.5, 0.5),
				new ConhecimentoProperties.Embedding(url, "voyage-4-lite", 1024,
						Duration.ofSeconds(2), timeoutLeitura, retentativas, esperaInicial, CHAVE),
				new ConhecimentoProperties.Rerank("rerank-2.5", Duration.ofSeconds(2), Duration.ofSeconds(3), 1,
						esperaInicial));
	}

	/**
	 * As propriedades padrão do fixture com a URL base do embedding dada e o rerank com as retentativas e o timeout
	 * de leitura dados (espera inicial de 1 ms).
	 */
	public static ConhecimentoProperties propriedadesRerank(String url, int retentativas, Duration timeoutLeitura) {
		ConhecimentoProperties padrao = propriedades();
		ConhecimentoProperties.Embedding embedding = padrao.embedding();
		return new ConhecimentoProperties(
				padrao.extracao(),
				padrao.trecho(),
				padrao.busca(),
				new ConhecimentoProperties.Embedding(url, embedding.modelo(), embedding.dimensoes(),
						embedding.timeoutConexao(), embedding.timeoutLeitura(), embedding.retentativas(),
						embedding.esperaInicial(), embedding.apiKey()),
				new ConhecimentoProperties.Rerank(padrao.rerank().modelo(), padrao.rerank().timeoutConexao(),
						timeoutLeitura, retentativas, Duration.ofMillis(1)));
	}
}
