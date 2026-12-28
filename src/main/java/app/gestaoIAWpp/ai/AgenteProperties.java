package app.gestaoIAWpp.ai;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("agente")
public record AgenteProperties(
        @DefaultValue("claude-haiku-5-5") String modelo,
        @DefaultValue("low") String effort,
        @DefaultValue("5") int maxIteracoes,
        @DefaultValue Memoria memoria) {

    /**
     * @param inatividade      sem atividade há mais que isso, a memória é apagada
     * @param intervaloLimpeza de quanto em quanto tempo as memórias vencidas são apagadas
     */
    public record Memoria(
            @DefaultValue("24h") Duration inatividade,
            @DefaultValue("1h") Duration intervaloLimpeza) {
    }
}
