package br.gov.sp.cpma;

import org.springframework.test.context.TestPropertySource;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Chave do terminal, IPs liberados e filtro de IP fixos para o teste (B98, L06-11).
 * Sem isto os testes do totem usavam o padrao do application.properties, e quem tivesse
 * CPMA_TOTEM_TERMINAL_KEY ou CPMA_TOTEM_ALLOWED_IPS no ambiente via 403 sem relacao com o codigo:
 * o TestPropertySource vale mais que a variavel de ambiente. A classe pode trocar os IPs com o seu.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@TestPropertySource(properties = {
        "cpma.totem.terminal-key=" + TotemDeTeste.CHAVE,
        "cpma.totem.allowed-ips=127.0.0.1,0:0:0:0:0:0:0:1,localhost,::1",
        "cpma.totem.ip-filter-enabled=true"
})
public @interface TotemDeTeste {
    /** A chave que os testes mandam em X-Totem-Terminal-Key. */
    String CHAVE = "chave-do-terminal-de-teste";
}
