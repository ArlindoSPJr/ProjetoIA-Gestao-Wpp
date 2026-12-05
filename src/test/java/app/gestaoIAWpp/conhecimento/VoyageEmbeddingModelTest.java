package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingOptions;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.backoff.BackOffExecution;
import org.springframework.web.client.RestClient;

class VoyageEmbeddingModelTest {

	private static final String URL = "http://voyage.test/v1/embeddings";

	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer servidor = MockRestServiceServer.bindTo(builder).build();
	private final VoyageEmbeddingModel modelo = new VoyageEmbeddingModel(
			ConhecimentoTeste.propriedades(2, Duration.ofMillis(1)), builder);

	private static String vetor(int tamanho, double valor) {
		return IntStream.range(0, tamanho).mapToObj(i -> Double.toString(valor))
				.collect(Collectors.joining(",", "[", "]"));
	}

	private static String item(int index, int tamanho, double valor) {
		return "{\"index\":" + index + ",\"embedding\":" + vetor(tamanho, valor) + "}";
	}

	private static String resposta(String... itens) {
		return "{\"data\":[" + String.join(",", itens) + "],\"model\":\"voyage-4-lite\"}";
	}

	private void esperaPost(String corpoDeResposta) {
		servidor.expect(requestTo(URL))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("Authorization", "Bearer chave-secreta-de-teste"))
				.andRespond(withSuccess(corpoDeResposta, MediaType.APPLICATION_JSON));
	}

	@Test
	@DisplayName("T44 documentos viajam com input_type document, modelo, dimensão e chave")
	void deveEnviarInputTypeDocument_quandoGeraEmbeddingDeDocumentos() {
		servidor.expect(requestTo(URL))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("Authorization", "Bearer chave-secreta-de-teste"))
				.andExpect(jsonPath("$.input_type").value("document"))
				.andExpect(jsonPath("$.model").value("voyage-4-lite"))
				.andExpect(jsonPath("$.output_dimension").value(1024))
				.andExpect(jsonPath("$.input[0]").value("primeiro"))
				.andExpect(jsonPath("$.input[1]").value("segundo"))
				.andExpect(jsonPath("$.input.length()").value(2))
				.andRespond(withSuccess(resposta(item(0, 1024, 0.1), item(1, 1024, 0.2)), MediaType.APPLICATION_JSON));
		List<Document> documentos = List.of(new Document("primeiro"), new Document("segundo"));

		List<float[]> vetores = modelo.embed(documentos, EmbeddingOptions.builder().build(),
				lista -> List.of(lista));

		assertThat(vetores).hasSize(2);
		assertThat(vetores.get(0)).hasSize(1024);
		assertThat(vetores.get(1)).hasSize(1024);
		servidor.verify();
	}

	@Test
	@DisplayName("T45 pergunta viaja com input_type query")
	void deveEnviarInputTypeQuery_quandoGeraEmbeddingDePergunta() {
		servidor.expect(requestTo(URL))
				.andExpect(jsonPath("$.input_type").value("query"))
				.andExpect(jsonPath("$.input[0]").value("pergunta"))
				.andExpect(jsonPath("$.input.length()").value(1))
				.andRespond(withSuccess(resposta(item(0, 1024, 0.3)), MediaType.APPLICATION_JSON));

		float[] vetor = modelo.embed("pergunta");

		assertThat(vetor).hasSize(1024);
		assertThat(vetor[0]).isEqualTo(0.3f);
		servidor.verify();
	}

	@Test
	@DisplayName("embed(Document) usa input_type document")
	void deveEnviarInputTypeDocument_quandoGeraEmbeddingDeUmDocumento() {
		servidor.expect(requestTo(URL))
				.andExpect(jsonPath("$.input_type").value("document"))
				.andExpect(jsonPath("$.input[0]").value("conteudo"))
				.andRespond(withSuccess(resposta(item(0, 1024, 0.4)), MediaType.APPLICATION_JSON));

		float[] vetor = modelo.embed(new Document("conteudo"));

		assertThat(vetor[0]).isEqualTo(0.4f);
		servidor.verify();
	}

	@Test
	@DisplayName("T46 resposta fora de ordem volta na ordem dos textos")
	void deveReordenarPorIndex_quandoRespostaVemForaDeOrdem() {
		esperaPost(resposta(item(1, 1024, 0.2), item(0, 1024, 0.1)));

		List<float[]> vetores = modelo.embed(List.of("a", "b"));

		assertThat(vetores.get(0)[0]).isEqualTo(0.1f);
		assertThat(vetores.get(1)[0]).isEqualTo(0.2f);
		servidor.verify();
	}

	@Test
	@DisplayName("T47 menos vetores que textos")
	void deveLancarFalhaEmbedding_quandoVoltaMenosVetoresQueTextos() {
		esperaPost(resposta(item(0, 1024, 0.1)));

		assertThatThrownBy(() -> modelo.embed(List.of("a", "b"))).isInstanceOf(FalhaEmbeddingException.class);
	}

	static Stream<Arguments> respostasInvalidas() {
		return Stream.of(
				Arguments.of("index repetido", resposta(item(0, 1024, 0.1), item(0, 1024, 0.2))),
				Arguments.of("index fora da faixa", resposta(item(0, 1024, 0.1), item(2, 1024, 0.2))),
				Arguments.of("index negativo", resposta(item(0, 1024, 0.1), item(-1, 1024, 0.2))),
				Arguments.of("data ausente", "{}"),
				Arguments.of("embedding ausente", resposta(item(0, 1024, 0.1), "{\"index\":1}")),
				Arguments.of("embedding com null", resposta(item(0, 1024, 0.1),
						"{\"index\":1,\"embedding\":" + vetor(1023, 0.2).replace("]", ",null]") + "}")));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("respostasInvalidas")
	@DisplayName("T47 resposta inconsistente")
	void deveLancarFalhaEmbedding_quandoRespostaInconsistente(String caso, String corpo) {
		esperaPost(corpo);

		assertThatThrownBy(() -> modelo.embed(List.of("a", "b"))).isInstanceOf(FalhaEmbeddingException.class);
	}

	@Test
	@DisplayName("T47 resposta 200 sem corpo")
	void deveLancarFalhaEmbedding_quandoRespostaVemSemCorpo() {
		servidor.expect(requestTo(URL)).andRespond(withSuccess());

		assertThatThrownBy(() -> modelo.embed("pergunta")).isInstanceOf(FalhaEmbeddingException.class);
	}

	@Test
	@DisplayName("T48 vetor com dimensão errada")
	void deveLancarFalhaEmbedding_quandoVetorTemDimensaoDiferente() {
		esperaPost(resposta(item(0, 512, 0.1)));

		assertThatThrownBy(() -> modelo.embed("pergunta")).isInstanceOf(FalhaEmbeddingException.class);
	}

	@Test
	@DisplayName("T53 dimensions() não faz HTTP")
	void deveDevolverDimensoesConfiguradas_semChamadaHttp() {
		assertThat(modelo.dimensions()).isEqualTo(1024);

		servidor.verify();
	}

	@Test
	@DisplayName("T51 401 vira FalhaEmbeddingException sem chave nem corpo na mensagem e sem retentativa")
	void deveLancarFalhaEmbeddingSemSegredos_quandoVoyageResponde401() {
		servidor.expect(requestTo(URL))
				.andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
						.body("{\"detail\":\"segredo\"}"));

		assertThatThrownBy(() -> modelo.embed("pergunta"))
				.isInstanceOf(FalhaEmbeddingException.class)
				.hasMessageContaining("401")
				.message().doesNotContain("chave-secreta-de-teste").doesNotContain("segredo");
		servidor.verify();
	}

	@Test
	@DisplayName("falha de comunicação é retentada e vira FalhaEmbeddingException (RN17)")
	void deveLancarFalhaEmbedding_quandoFalhaDeComunicacao() {
		servidor.expect(times(3), requestTo(URL))
				.andRespond(request -> {
					throw new IOException("conexão recusada: chave-secreta-de-teste");
				});

		assertThatThrownBy(() -> modelo.embed("pergunta"))
				.isInstanceOf(FalhaEmbeddingException.class)
				.message().doesNotContain("chave-secreta-de-teste");
		servidor.verify();
	}

	@Test
	@DisplayName("T49 429 é retentado e a segunda requisição devolve o vetor")
	void deveDevolverVetor_quando429SeguidoDeSucesso() {
		servidor.expect(times(1), requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
		servidor.expect(times(1), requestTo(URL))
				.andRespond(withSuccess(resposta(item(0, 1024, 0.5)), MediaType.APPLICATION_JSON));

		float[] vetor = modelo.embed("pergunta");

		assertThat(vetor[0]).isEqualTo(0.5f);
		servidor.verify();
	}

	@Test
	@DisplayName("T50 503 em todas as tentativas faz exatamente 3 requisições e falha")
	void deveLancarFalhaEmbeddingAposTresRequisicoes_quandoTodasAsTentativasDao503() {
		servidor.expect(times(3), requestTo(URL))
				.andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).body("{\"detail\":\"segredo\"}"));

		assertThatThrownBy(() -> modelo.embed("pergunta"))
				.isInstanceOf(FalhaEmbeddingException.class)
				.hasMessageContaining("503")
				.message().doesNotContain("chave-secreta-de-teste").doesNotContain("segredo");
		servidor.verify();
	}

	@Test
	@DisplayName("T50 (limite) sucesso na última tentativa permitida devolve o vetor")
	void deveDevolverVetor_quandoSucessoNaUltimaTentativaPermitida() {
		servidor.expect(times(2), requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
		servidor.expect(times(1), requestTo(URL))
				.andRespond(withSuccess(resposta(item(0, 1024, 0.6)), MediaType.APPLICATION_JSON));

		float[] vetor = modelo.embed("pergunta");

		assertThat(vetor[0]).isEqualTo(0.6f);
		servidor.verify();
	}

	@Test
	@DisplayName("espera entre retentativas é multiplicada por 3")
	void deveMultiplicarEsperaPor3_quandoConfiguraBackoff() {
		RetryPolicy politica = VoyageEmbeddingModel.politica(
				ConhecimentoTeste.propriedades(3, Duration.ofMillis(1)).embedding());

		BackOffExecution espera = politica.getBackOff().start();

		assertThat(espera.nextBackOff()).isEqualTo(1);
		assertThat(espera.nextBackOff()).isEqualTo(3);
		assertThat(espera.nextBackOff()).isEqualTo(9);
		assertThat(espera.nextBackOff()).isEqualTo(BackOffExecution.STOP);
	}
}
