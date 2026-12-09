package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class VoyageRerankerTest {

	private static final String URL = "http://voyage.test/v1/rerank";
	private static final String PERGUNTA = "quanto tempo leva a entrega?";
	private static final List<String> TEXTOS = List.of("Política > Frete\n\nEntregamos em 3 dias.", "Trocas > Prazo");
	private static final String SUCESSO = "{\"data\":[{\"index\":1,\"relevance_score\":0.8},{\"index\":0,\"relevance_score\":0.1}]}";

	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer servidor = MockRestServiceServer.bindTo(builder).build();
	private final VoyageReranker reranker = new VoyageReranker(
			ConhecimentoTeste.propriedades(2, Duration.ofMillis(1)), builder);

	private static String data(String... itens) {
		return "{\"data\":[" + String.join(",", itens) + "]}";
	}

	private void esperaPost(String corpoDeResposta) {
		servidor.expect(requestTo(URL))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("Authorization", "Bearer chave-secreta-de-teste"))
				.andRespond(withSuccess(corpoDeResposta, MediaType.APPLICATION_JSON));
	}

	private List<NotaRelevancia> reordenarTextos() {
		return reranker.reordenar(PERGUNTA, TEXTOS);
	}

	@Test
	@DisplayName("BH21 notas voltam na ordem dos textos, mesmo com a resposta fora de ordem, e a requisição segue o contrato")
	void deveDevolverNotasNaOrdemDosTextos_quandoRespostaVemForaDeOrdem() {
		servidor.expect(requestTo(URL))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("Authorization", "Bearer chave-secreta-de-teste"))
				.andExpect(jsonPath("$.query").value(PERGUNTA))
				.andExpect(jsonPath("$.model").value("rerank-3-lite"))
				.andExpect(jsonPath("$.documents[0]").value(TEXTOS.get(0)))
				.andExpect(jsonPath("$.documents[1]").value(TEXTOS.get(1)))
				.andExpect(jsonPath("$.documents.length()").value(2))
				.andExpect(jsonPath("$.top_k").doesNotExist())
				.andRespond(withSuccess("{\"object\":\"list\",\"data\":[{\"index\":1,\"relevance_score\":0.8},"
						+ "{\"index\":0,\"relevance_score\":0}],\"model\":\"rerank-2.5\",\"usage\":{\"total_tokens\":42}}",
						MediaType.APPLICATION_JSON));

		List<NotaRelevancia> notas = reordenarTextos();

		assertThat(notas).containsExactly(new NotaRelevancia(0, 0.0), new NotaRelevancia(1, 0.8));
		servidor.verify();
	}

	@Test
	@DisplayName("BH22 429 é retentado e a segunda requisição devolve as notas")
	void deveDevolverNotas_quando429SeguidoDeSucesso() {
		servidor.expect(times(1), requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
		servidor.expect(times(1), requestTo(URL)).andRespond(withSuccess(SUCESSO, MediaType.APPLICATION_JSON));

		List<NotaRelevancia> notas = reordenarTextos();

		assertThat(notas).containsExactly(new NotaRelevancia(0, 0.1), new NotaRelevancia(1, 0.8));
		servidor.verify();
	}

	@Test
	@DisplayName("BH23 503 em todas as tentativas faz exatamente 2 requisições e falha sem segredos")
	void deveLancarFalhaRerankAposDuasRequisicoes_quandoTodasAsTentativasDao503() {
		servidor.expect(times(2), requestTo(URL))
				.andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).body("{\"detail\":\"segredo\"}"));

		assertThatThrownBy(this::reordenarTextos)
				.isInstanceOf(FalhaRerankException.class)
				.hasMessageContaining("503")
				.message().doesNotContain("chave-secreta-de-teste").doesNotContain("segredo");
		servidor.verify();
	}

	@Test
	@DisplayName("BH24 timeout de leitura seguido de sucesso devolve as notas")
	void deveDevolverNotas_quandoTimeoutDeLeituraSeguidoDeSucesso() {
		servidor.expect(times(1), requestTo(URL))
				.andRespond(request -> {
					throw new SocketTimeoutException("Read timed out");
				});
		servidor.expect(times(1), requestTo(URL)).andRespond(withSuccess(SUCESSO, MediaType.APPLICATION_JSON));

		List<NotaRelevancia> notas = reordenarTextos();

		assertThat(notas).containsExactly(new NotaRelevancia(0, 0.1), new NotaRelevancia(1, 0.8));
		servidor.verify();
	}

	@Test
	@DisplayName("CA13 falha de comunicação esgota as retentativas e vira FalhaRerankException sem a chave")
	void deveLancarFalhaRerankSemChave_quandoFalhaDeComunicacaoEsgotaAsRetentativas() {
		servidor.expect(times(2), requestTo(URL))
				.andRespond(request -> {
					throw new IOException("conexão recusada: chave-secreta-de-teste");
				});

		assertThatThrownBy(this::reordenarTextos)
				.isInstanceOf(FalhaRerankException.class)
				.message().doesNotContain("chave-secreta-de-teste");
		servidor.verify();
	}

	@Test
	@DisplayName("BH25 401 vira FalhaRerankException sem chave nem corpo na mensagem e sem retentativa")
	void deveLancarFalhaRerankSemRetentar_quandoVoyageResponde401() {
		servidor.expect(times(1), requestTo(URL))
				.andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
						.body("{\"detail\":\"segredo\"}"));

		assertThatThrownBy(this::reordenarTextos)
				.isInstanceOf(FalhaRerankException.class)
				.hasMessageContaining("401")
				.message().doesNotContain("chave-secreta-de-teste").doesNotContain("segredo");
		servidor.verify();
	}

	static Stream<Arguments> respostasIncoerentes() {
		return Stream.of(
				Arguments.of("menos itens que textos", data("{\"index\":0,\"relevance_score\":0.5}")),
				Arguments.of("index repetido", data("{\"index\":0,\"relevance_score\":0.5}",
						"{\"index\":0,\"relevance_score\":0.4}")),
				Arguments.of("index fora da faixa", data("{\"index\":0,\"relevance_score\":0.5}",
						"{\"index\":2,\"relevance_score\":0.4}")),
				Arguments.of("index negativo", data("{\"index\":0,\"relevance_score\":0.5}",
						"{\"index\":-1,\"relevance_score\":0.4}")),
				Arguments.of("index ausente", data("{\"index\":0,\"relevance_score\":0.5}",
						"{\"relevance_score\":0.4}")),
				Arguments.of("item nulo", data("null", "{\"index\":1,\"relevance_score\":0.4}")),
				Arguments.of("nota ausente", data("{\"index\":0,\"relevance_score\":0.5}", "{\"index\":1}")),
				Arguments.of("data ausente", "{}"));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("respostasIncoerentes")
	@DisplayName("BH26 resposta incoerente vira FalhaRerankException sem retentativa")
	void deveLancarFalhaRerankSemRetentar_quandoRespostaIncoerente(String caso, String corpo) {
		servidor.expect(times(1), requestTo(URL)).andRespond(withSuccess(corpo, MediaType.APPLICATION_JSON));

		assertThatThrownBy(this::reordenarTextos).isInstanceOf(FalhaRerankException.class);
		servidor.verify();
	}

	@Test
	@DisplayName("BH26 resposta 200 sem corpo vira FalhaRerankException")
	void deveLancarFalhaRerank_quandoRespostaVemSemCorpo() {
		servidor.expect(times(1), requestTo(URL)).andRespond(withSuccess());

		assertThatThrownBy(this::reordenarTextos).isInstanceOf(FalhaRerankException.class);
		servidor.verify();
	}

	@Test
	@DisplayName("BH27 timeout de conexão do cliente HTTP vem da configuração do rerank")
	void deveConfigurarTimeoutDeConexao_quandoCriaClienteHttp() {
		HttpClient cliente = VoyageReranker.clienteHttp(ConhecimentoTeste.propriedades().rerank());

		assertThat(cliente.connectTimeout()).isEqualTo(Optional.of(Duration.ofSeconds(2)));
	}

	@Test
	@Timeout(10)
	@DisplayName("BH27 primeira resposta estoura o timeout de leitura real e a segunda devolve as notas")
	void deveDevolverNotas_quandoPrimeiraRespostaEstouraTimeoutDeLeituraReal() throws IOException {
		CountDownLatch seguraPrimeira = new CountDownLatch(1);
		AtomicInteger requisicoes = new AtomicInteger();
		ExecutorService executor = Executors.newCachedThreadPool();
		HttpServer servidorReal = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		servidorReal.setExecutor(executor);
		servidorReal.createContext("/v1/rerank", troca -> {
			try (troca) {
				troca.getRequestBody().readAllBytes();
				if (requisicoes.incrementAndGet() == 1) {
					segurar(seguraPrimeira);
					return;
				}
				byte[] corpo = "{\"data\":[{\"index\":0,\"relevance_score\":0.9}]}".getBytes(StandardCharsets.UTF_8);
				troca.getResponseHeaders().add("Content-Type", "application/json");
				troca.sendResponseHeaders(200, corpo.length);
				troca.getResponseBody().write(corpo);
			} catch (IOException e) {
				// o cliente já desistiu da primeira requisição ao estourar o timeout de leitura
			}
		});
		servidorReal.start();
		try {
			int porta = servidorReal.getAddress().getPort();
			VoyageReranker rerankerReal = new VoyageReranker(ConhecimentoTeste.propriedadesRerank(
					"http://" + InetAddress.getLoopbackAddress().getHostAddress() + ":" + porta + "/v1", 1,
					Duration.ofMillis(500)));

			List<NotaRelevancia> notas = rerankerReal.reordenar(PERGUNTA, List.of("único texto"));

			assertThat(notas).containsExactly(new NotaRelevancia(0, 0.9));
			assertThat(requisicoes).hasValue(2);
		} finally {
			seguraPrimeira.countDown();
			servidorReal.stop(0);
			executor.shutdownNow();
		}
	}

	private static void segurar(CountDownLatch trava) {
		try {
			trava.await(10, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
