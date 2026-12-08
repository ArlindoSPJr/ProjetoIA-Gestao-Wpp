package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * Garante que o {@link ConhecimentoProperties} é a fonte dos valores padrão: o application.yaml só informa
 * o que muda por ambiente (hoje, a chave da Voyage) e os demais campos vêm dos {@code @DefaultValue}.
 */
class ConhecimentoPropertiesTest {

	private static ConhecimentoProperties ligar(Map<String, Object> propriedades) {
		return new Binder(new MapConfigurationPropertySource(propriedades))
				.bind("conhecimento", Bindable.of(ConhecimentoProperties.class))
				.get();
	}

	@Test
	@DisplayName("Só a chave da Voyage informada: todos os outros campos recebem os padrões")
	void deveUsarPadroes_quandoSoAChaveDaVoyageEInformada() {
		ConhecimentoProperties propriedades = ligar(Map.of("conhecimento.embedding.api-key", "chave-do-ambiente"));

		assertThat(propriedades.embedding().apiKey()).isEqualTo("chave-do-ambiente");
		assertThat(propriedades.extracao().modelo()).isEqualTo("claude-haiku-5-5");
		assertThat(propriedades.extracao().maxTokens()).isEqualTo(8192);
		assertThat(propriedades.trecho().maxCaracteres()).isEqualTo(2000);
		assertThat(propriedades.busca().topK()).isEqualTo(4);
		assertThat(propriedades.busca().similaridadeMinima()).isEqualTo(0.5);
		assertThat(propriedades.busca().candidatos()).isEqualTo(20);
		assertThat(propriedades.busca().rrfK()).isEqualTo(60);
		assertThat(propriedades.busca().corteRelevancia()).isEqualTo(0.5);
		assertThat(propriedades.rerank().modelo()).isEqualTo("rerank-2.5");
		assertThat(propriedades.rerank().timeoutConexao()).isEqualTo(Duration.ofSeconds(2));
		assertThat(propriedades.rerank().timeoutLeitura()).isEqualTo(Duration.ofSeconds(3));
		assertThat(propriedades.rerank().retentativas()).isEqualTo(1);
		assertThat(propriedades.rerank().esperaInicial()).isEqualTo(Duration.ofMillis(200));
		assertThat(propriedades.embedding().url()).isEqualTo("https://api.voyageai.com/v1");
		assertThat(propriedades.embedding().modelo()).isEqualTo("voyage-4-lite");
		assertThat(propriedades.embedding().dimensoes()).isEqualTo(1024);
		assertThat(propriedades.embedding().timeoutConexao()).isEqualTo(Duration.ofSeconds(2));
		assertThat(propriedades.embedding().timeoutLeitura()).isEqualTo(Duration.ofSeconds(10));
		assertThat(propriedades.embedding().retentativas()).isEqualTo(2);
		assertThat(propriedades.embedding().esperaInicial()).isEqualTo(Duration.ofMillis(200));
	}

	@Test
	@DisplayName("Um valor sobrescrito vale e os demais continuam nos padrões")
	void deveRespeitarOValorSobrescrito_quandoUmCampoEInformado() {
		ConhecimentoProperties propriedades = ligar(Map.of(
				"conhecimento.embedding.api-key", "chave-do-ambiente",
				"conhecimento.busca.top-k", "7",
				"conhecimento.busca.corte-relevancia", "0.7",
				"conhecimento.rerank.timeout-leitura", "5s"));

		assertThat(propriedades.busca().topK()).isEqualTo(7);
		assertThat(propriedades.busca().corteRelevancia()).isEqualTo(0.7);
		assertThat(propriedades.busca().candidatos()).isEqualTo(20);
		assertThat(propriedades.busca().rrfK()).isEqualTo(60);
		assertThat(propriedades.rerank().timeoutLeitura()).isEqualTo(Duration.ofSeconds(5));
		assertThat(propriedades.rerank().modelo()).isEqualTo("rerank-2.5");
		assertThat(propriedades.rerank().retentativas()).isEqualTo(1);
		assertThat(propriedades.busca().similaridadeMinima()).isEqualTo(0.5);
		assertThat(propriedades.trecho().maxCaracteres()).isEqualTo(2000);
		assertThat(propriedades.embedding().modelo()).isEqualTo("voyage-4-lite");
		assertThat(propriedades.embedding().retentativas()).isEqualTo(2);
	}
}
