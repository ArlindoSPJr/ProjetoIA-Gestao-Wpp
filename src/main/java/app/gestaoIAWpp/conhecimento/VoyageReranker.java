package app.gestaoIAWpp.conhecimento;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Cliente da API {@code /rerank} da Voyage AI. {@link #reordenar} manda a pergunta e os textos e devolve uma nota
 * por texto, na ordem dos textos (a posição {@code i} traz {@code indice == i}), qualquer que seja a ordem da
 * resposta. Erro HTTP ou de rede vira {@link FalhaRerankException} com o código HTTP, nunca com a chave nem o corpo
 * da resposta. A retentativa (429, 5xx, I/O) segue a mesma regra do {@link VoyageEmbeddingModel}, com a
 * configuração do bloco {@code conhecimento.rerank}; resposta incoerente não é retentada.
 */
@Component
class VoyageReranker {

    private final ConhecimentoProperties.Rerank configuracao;
    private final RestClient cliente;
    private final RetryTemplate retentativas;

    /** O builder é criado aqui, já com os timeouts de conexão e de leitura do rerank. */
    @Autowired
    VoyageReranker(ConhecimentoProperties propriedades) {
        this(propriedades, RestClient.builder().requestFactory(fabricaDeRequisicao(propriedades.rerank())));
    }

    /** Usado pelos testes com {@code MockRestServiceServer}: não troca a request factory, senão sobrescreve o mock. */
    VoyageReranker(ConhecimentoProperties propriedades, RestClient.Builder builder) {
        this.configuracao = propriedades.rerank();
        this.cliente = builder
                .baseUrl(propriedades.embedding().url())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + propriedades.embedding().apiKey())
                .build();
        this.retentativas = new RetryTemplate(politica(configuracao));
    }

    static HttpClient clienteHttp(ConhecimentoProperties.Rerank configuracao) {
        return HttpClient.newBuilder().connectTimeout(configuracao.timeoutConexao()).build();
    }

    private static JdkClientHttpRequestFactory fabricaDeRequisicao(ConhecimentoProperties.Rerank configuracao) {
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(clienteHttp(configuracao));
        fabrica.setReadTimeout(configuracao.timeoutLeitura());
        return fabrica;
    }

    static RetryPolicy politica(ConhecimentoProperties.Rerank configuracao) {
        return RetryPolicy.builder()
                .maxRetries(configuracao.retentativas())
                .delay(configuracao.esperaInicial())
                .multiplier(3)
                .predicate(VoyageEmbeddingModel::retentavel)
                .build();
    }

    List<NotaRelevancia> reordenar(String pergunta, List<String> textos) {
        Map<String, Object> corpo = Map.of(
                "query", pergunta,
                "model", configuracao.modelo(),
                "documents", textos);
        try {
            RespostaVoyage resposta = retentativas.invoke(() -> cliente.post()
                    .uri("/rerank")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(corpo)
                    .retrieve()
                    .body(RespostaVoyage.class));
            return ordenar(resposta, textos.size());
        } catch (RestClientResponseException e) {
            throw new FalhaRerankException("Voyage respondeu HTTP " + e.getStatusCode().value() + " no rerank");
        } catch (RestClientException e) {
            throw new FalhaRerankException("Falha de comunicação com a Voyage no rerank");
        }
    }

    private List<NotaRelevancia> ordenar(RespostaVoyage resposta, int esperados) {
        if (resposta == null || resposta.data() == null || resposta.data().size() != esperados) {
            throw new FalhaRerankException("A Voyage devolveu uma quantidade de notas diferente da pedida");
        }
        NotaRelevancia[] ordenadas = new NotaRelevancia[esperados];
        for (Item item : resposta.data()) {
            colocar(ordenadas, item);
        }
        return Arrays.asList(ordenadas);
    }

    private void colocar(NotaRelevancia[] ordenadas, Item item) {
        if (item == null || item.index() == null || item.relevanceScore() == null) {
            throw new FalhaRerankException("A Voyage devolveu um item sem index ou sem nota");
        }
        int indice = item.index();
        if (indice < 0 || indice >= ordenadas.length || ordenadas[indice] != null) {
            throw new FalhaRerankException("A Voyage devolveu um index repetido ou fora da faixa");
        }
        ordenadas[indice] = new NotaRelevancia(indice, item.relevanceScore());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record RespostaVoyage(List<Item> data) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Item(Integer index, @JsonProperty("relevance_score") Double relevanceScore) {
    }
}
