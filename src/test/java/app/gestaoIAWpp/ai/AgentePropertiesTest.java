package app.gestaoIAWpp.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class AgentePropertiesTest {

    @Test
    void deveAceitarOsPadroes_quandoNadaEhConfigurado() {
        var memoria = new Binder(new MapConfigurationPropertySource(Map.of()))
                .bindOrCreate("agente", AgenteProperties.class)
                .memoria();

        assertThat(memoria.turnosParaCompactar()).isEqualTo(10);
        assertThat(memoria.turnosMantidos()).isEqualTo(3);
        assertThat(memoria.tetoTurnos()).isEqualTo(15);
    }

    @ParameterizedTest(name = "compactar {0}, mantidos {1}, teto {2}")
    @CsvSource({
            "10, 0, 15",  // nada mantido
            "10, 10, 15", // mantidos = compactar
            "15, 3, 15"   // compactar = teto
    })
    void deveRecusar_quandoOsLimitesNaoRespeitamAOrdem(int compactar, int mantidos, int teto) {
        assertThatIllegalArgumentException().isThrownBy(() -> new AgenteProperties.Memoria(
                Duration.ofHours(24), Duration.ofHours(1), compactar, mantidos, teto));
    }
}
