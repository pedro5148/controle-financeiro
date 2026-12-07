package meufinanceiro_api.financeiro.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
@EnableScheduling
public class RecorrenciaConfig {

    public static final ZoneId ZONA_PADRAO = ZoneId.of("America/Sao_Paulo");

    @Bean
    public Clock systemClock() {
        return Clock.system(ZONA_PADRAO);
    }
}
