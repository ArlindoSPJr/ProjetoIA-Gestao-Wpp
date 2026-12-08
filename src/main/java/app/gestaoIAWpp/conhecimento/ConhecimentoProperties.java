package app.gestaoIAWpp.conhecimento;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Configuração do bloco {@code conhecimento:} do application.yaml; todo campo tem padrão, então o bloco é opcional. */
@ConfigurationProperties("conhecimento")
public record ConhecimentoProperties(
        @DefaultValue Extracao extracao,
        @DefaultValue Trecho trecho,
        @DefaultValue Busca busca,
        @DefaultValue Embedding embedding,
        @DefaultValue Rerank rerank) {

    public record Extracao(
            @DefaultValue("claude-haiku-5-5") String modelo,
            @DefaultValue("8192") int maxTokens) {
    }

    public record Trecho(@DefaultValue("2000") int maxCaracteres) {
    }

    public record Busca(
            @DefaultValue("4") int topK,
            @DefaultValue("20") int candidatos,
            @DefaultValue("60") int rrfK,
            @DefaultValue("0.5") double corteRelevancia,
            @DefaultValue("0.5") double similaridadeMinima) {
    }

    public record Rerank(
            @DefaultValue("rerank-2.5") String modelo,
            @DefaultValue("2s") Duration timeoutConexao,
            @DefaultValue("3s") Duration timeoutLeitura,
            @DefaultValue("1") int retentativas,
            @DefaultValue("200ms") Duration esperaInicial) {
    }

    public record Embedding(
            @DefaultValue("https://api.voyageai.com/v1") String url,
            @DefaultValue("voyage-4-lite") String modelo,
            @DefaultValue("1024") int dimensoes,
            @DefaultValue("2s") Duration timeoutConexao,
            @DefaultValue("10s") Duration timeoutLeitura,
            @DefaultValue("2") int retentativas,
            @DefaultValue("200ms") Duration esperaInicial,
            @DefaultValue("") String apiKey) {
    }
}
