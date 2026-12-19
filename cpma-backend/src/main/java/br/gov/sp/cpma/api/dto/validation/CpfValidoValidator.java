package br.gov.sp.cpma.api.dto.validation;

import br.gov.sp.cpma.domain.util.Cpf;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class CpfValidoValidator implements ConstraintValidator<CpfValido, String> {

    @Override
    public boolean isValid(String valor, ConstraintValidatorContext context) {
        return valor == null || valor.isBlank() || Cpf.isValido(valor);
    }
}
