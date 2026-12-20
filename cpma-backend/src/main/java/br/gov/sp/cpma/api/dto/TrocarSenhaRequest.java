package br.gov.sp.cpma.api.dto;

import jakarta.validation.constraints.NotBlank;

/** {@code respostaSecreta} ausente ou em branco mantem a atual. */
public record TrocarSenhaRequest(
        @NotBlank(message = "CPF e obrigatorio") String cpf,
        @NotBlank(message = "Senha atual e obrigatoria") String senhaAtual,
        @NotBlank(message = "Nova senha e obrigatoria") String novaSenha,
        String respostaSecreta) {
}
