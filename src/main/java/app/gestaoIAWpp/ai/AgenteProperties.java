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
     * @param inatividade         sem atividade há mais que isso, a memória é apagada
     * @param intervaloLimpeza    de quanto em quanto tempo as memórias vencidas são apagadas
     * @param turnosParaCompactar ao fim do turno com este número de turnos literais, a memória é compactada
     * @param turnosMantidos      turnos que continuam literais depois da compactação
     * @param tetoTurnos          com este número de turnos literais, os antigos saem mesmo sem notas novas
     */
    public record Memoria(
            @DefaultValue("24h") Duration inatividade,
            @DefaultValue("1h") Duration intervaloLimpeza,
            @DefaultValue("10") int turnosParaCompactar,
            @DefaultValue("3") int turnosMantidos,
            @DefaultValue("15") int tetoTurnos) {

        public Memoria {
            if (turnosMantidos <= 0 || turnosParaCompactar <= turnosMantidos || tetoTurnos <= turnosParaCompactar) {
                throw new IllegalArgumentException(
                        "agente.memoria precisa de 0 < turnos-mantidos < turnos-para-compactar < teto-turnos.");
            }
        }
    }
}
