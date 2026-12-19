package br.gov.sp.cpma.api.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * CPF com digitos verificadores validos (regra em {@link br.gov.sp.cpma.domain.util.Cpf}).
 * Valor nulo ou em branco passa: a obrigatoriedade fica com {@code @NotBlank}.
 */
@Documented
@Constraint(validatedBy = CpfValidoValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface CpfValido {

    String message() default "CPF invalido: confira os digitos verificadores.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
