package br.gov.sp.cpma.api.dto;

import jakarta.validation.constraints.NotNull;

/** {@code minutosValidade} ausente ou nao positivo vale 60. */
public record GerarCodigoAcessoRequest(
        @NotNull(message = "O ID do apenado e obrigatorio.") Long usuarioId,
        @NotNull(message = "O ID do administrador responsavel e obrigatorio.") Long adminId,
        Integer minutosValidade) {

    public GerarCodigoAcessoRequest {
        minutosValidade = minutosValidade != null && minutosValidade > 0 ? minutosValidade : 60;
    }
}
