package app.gestaoIAWpp.conversa;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** O relógio do módulo, injetável para o teste fixar "agora" (ex.: a janela de 24h do quadro). */
@Configuration
class RelogioConfig {

    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }
}
