package br.gov.sp.cpma;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIf;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Teste que precisa do PostgreSQL descartavel de {@link BancoDeTeste}. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Tag("no-mutate")
@EnabledIf("br.gov.sp.cpma.BancoDeTeste#configurado")
public @interface TesteComBanco {
}
