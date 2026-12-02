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
		return new ConhecimentoProperties(
				new ConhecimentoProperties.Extracao("claude-haiku-5-5", 8192),
				new ConhecimentoProperties.Trecho(2000),
				new ConhecimentoProperties.Busca(4, 0.5),
				new ConhecimentoProperties.Embedding(URL_VOYAGE, "voyage-4-lite", 1024,
						Duration.ofSeconds(2), Duration.ofSeconds(10), 2, Duration.ofMillis(200), CHAVE));
	}
}
