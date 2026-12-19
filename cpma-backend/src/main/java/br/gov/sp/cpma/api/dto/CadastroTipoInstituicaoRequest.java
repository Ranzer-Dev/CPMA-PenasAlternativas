package br.gov.sp.cpma.api.dto;

import jakarta.validation.constraints.NotBlank;

public record CadastroTipoInstituicaoRequest(
        @NotBlank(message = "Tipo e obrigatorio") String tipo) {
}
