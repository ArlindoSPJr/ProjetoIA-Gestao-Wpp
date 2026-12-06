package app.gestaoIAWpp.conhecimento;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.net.http.HttpClient;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * {@link EmbeddingModel} sobre a API REST da Voyage AI. Só {@link #embed(String)} usa {@code input_type=query};
 * todos os outros caminhos usam {@code document}. Erro HTTP ou de rede vira {@link FalhaEmbeddingException} com
 * o código HTTP, nunca com a chave nem o corpo da resposta. Retenta HTTP 429, 5xx e erro de I/O até
 * {@code retentativas} vezes, com a espera inicial multiplicada por 3 a cada tentativa; os demais erros HTTP (4xx) e
 * a resposta incoerente não são retentados. Os timeouts de conexão e de leitura vêm da configuração; estourar um
 * deles é erro de I/O e é retentado.
 */
@Component
class VoyageEmbeddingModel implements EmbeddingModel {

    private static final String DOCUMENT = "document";
    private static final String QUERY = "query";

    private final ConhecimentoProperties.Embedding configuracao;
    private final RestClient cliente;
    private final RetryTemplate retentativas;

    /**
     * O {@code RestClient.Builder} autoconfigurado não é garantido no classpath, então o builder é criado aqui, já
     * com os timeouts de conexão e de leitura da configuração.
     */
    @Autowired
    VoyageEmbeddingModel(ConhecimentoProperties propriedades) {
        this(propriedades, RestClient.builder().requestFactory(fabricaDeRequisicao(propriedades.embedding())));
    }

    /** Usado pelos testes com {@code MockRestServiceServer}: não troca a request factory, senão sobrescreve o mock. */
    VoyageEmbeddingModel(ConhecimentoProperties propriedades, RestClient.Builder builder) {
        this.configuracao = propriedades.embedding();
        this.cliente = builder
                .baseUrl(configuracao.url())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + configuracao.apiKey())
                .build();
        this.retentativas = new RetryTemplate(politica(configuracao));
    }

    static HttpClient clienteHttp(ConhecimentoProperties.Embedding configuracao) {
        return HttpClient.newBuilder().connectTimeout(configuracao.timeoutConexao()).build();
    }

    private static JdkClientHttpRequestFactory fabricaDeRequisicao(ConhecimentoProperties.Embedding configuracao) {
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(clienteHttp(configuracao));
        fabrica.setReadTimeout(configuracao.timeoutLeitura());
        return fabrica;
    }

    static RetryPolicy politica(ConhecimentoProperties.Embedding configuracao) {
        return RetryPolicy.builder()
                .maxRetries(configuracao.retentativas())
                .delay(configuracao.esperaInicial())
                .multiplier(3)
                .predicate(VoyageEmbeddingModel::retentavel)
                .build();
    }

    static boolean retentavel(Throwable erro) {
        if (erro instanceof RestClientResponseException resposta) {
            return resposta.getStatusCode().value() == 429 || resposta.getStatusCode().is5xxServerError();
        }
        return erro instanceof ResourceAccessException;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<float[]> vetores = embeddings(request.getInstructions(), DOCUMENT);
        return new EmbeddingResponse(IntStream.range(0, vetores.size())
                .mapToObj(i -> new Embedding(vetores.get(i), i))
                .toList());
    }

    @Override
    public float[] embed(String texto) {
        return embeddings(List.of(texto), QUERY).get(0);
    }

    @Override
    public float[] embed(Document documento) {
        return embeddings(List.of(getEmbeddingContent(documento)), DOCUMENT).get(0);
    }

    @Override
    public int dimensions() {
        return configuracao.dimensoes();
    }

    private List<float[]> embeddings(List<String> textos, String inputType) {
        Map<String, Object> corpo = Map.of(
                "model", configuracao.modelo(),
                "input", textos,
                "output_dimension", configuracao.dimensoes(),
                "input_type", inputType);
        try {
            RespostaVoyage resposta = retentativas.invoke(() -> cliente.post()
                    .uri("/embeddings")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(corpo)
                    .retrieve()
                    .body(RespostaVoyage.class));
            return ordenar(resposta, textos.size());
        } catch (RestClientResponseException e) {
            throw new FalhaEmbeddingException("Voyage respondeu HTTP " + e.getStatusCode().value());
        } catch (RestClientException e) {
            throw new FalhaEmbeddingException("Falha de comunicação com a Voyage");
        }
    }

    private List<float[]> ordenar(RespostaVoyage resposta, int esperados) {
        if (resposta == null || resposta.data() == null || resposta.data().size() != esperados) {
            throw new FalhaEmbeddingException("A Voyage devolveu uma quantidade de vetores diferente da pedida");
        }
        float[][] ordenados = new float[esperados][];
        for (Item item : resposta.data()) {
            colocar(ordenados, item);
        }
        return Arrays.asList(ordenados);
    }

    private void colocar(float[][] ordenados, Item item) {
        if (item.index() < 0 || item.index() >= ordenados.length || ordenados[item.index()] != null) {
            throw new FalhaEmbeddingException("A Voyage devolveu um index repetido ou fora da faixa");
        }
        ordenados[item.index()] = paraVetor(item.embedding());
    }

    private float[] paraVetor(List<Float> numeros) {
        if (numeros == null || numeros.size() != configuracao.dimensoes()) {
            throw new FalhaEmbeddingException("A Voyage devolveu um vetor com tamanho diferente de " + configuracao.dimensoes());
        }
        float[] vetor = new float[numeros.size()];
        for (int i = 0; i < vetor.length; i++) {
            Float numero = numeros.get(i);
            if (numero == null) {
                throw new FalhaEmbeddingException("A Voyage devolveu um vetor com valor nulo");
            }
            vetor[i] = numero;
        }
        return vetor;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record RespostaVoyage(List<Item> data) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Item(int index, List<Float> embedding) {
    }
}
