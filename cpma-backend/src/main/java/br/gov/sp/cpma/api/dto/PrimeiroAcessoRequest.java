package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.api.dto.validation.CpfValido;
import jakarta.validation.constraints.NotBlank;

public record PrimeiroAcessoRequest(
        @NotBlank(message = "Nome e obrigatorio") String nome,
        @NotBlank(message = "CPF e obrigatorio") @CpfValido String cpf,
        @NotBlank(message = "Senha e obrigatoria") String senha,
        @NotBlank(message = "Resposta secreta e obrigatoria") String respostaSecreta) {
}
