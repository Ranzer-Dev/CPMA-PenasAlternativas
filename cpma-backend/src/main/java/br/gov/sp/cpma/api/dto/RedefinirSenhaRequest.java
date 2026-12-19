package br.gov.sp.cpma.api.dto;

import jakarta.validation.constraints.NotBlank;

public record RedefinirSenhaRequest(
        @NotBlank(message = "CPF e obrigatorio") String cpf,
        @NotBlank(message = "Resposta secreta e obrigatoria") String respostaSecreta,
        @NotBlank(message = "Nova senha e obrigatoria") String novaSenha) {
}
