package br.gov.sp.cpma.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/** O "hoje" das regras de jornada segue o fuso do CPMA, e nao o da maquina onde a API roda. */
@Configuration
public class RelogioConfig {

    @Bean
    public Clock relogio(@Value("${cpma.fuso-horario:America/Sao_Paulo}") String fuso) {
        return Clock.system(ZoneId.of(fuso));
    }
}
