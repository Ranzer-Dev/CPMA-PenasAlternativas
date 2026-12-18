package br.gov.sp.cpma.api.dto;

import jakarta.validation.constraints.NotBlank;

/** {@code terminalId} ausente vale "TOTEM_DEFAULT"; {@code threshold} ausente vale 0.65. */
public record ValidarBiometriaEtapa2Request(
        @NotBlank(message = "O codigo de acesso e obrigatorio.") String codigo,
        @NotBlank(message = "A foto capturada e obrigatoria para a avaliacao biometrica.") String fotoCapturadaBase64,
        String terminalId,
        Double threshold) {

    public ValidarBiometriaEtapa2Request {
        terminalId = terminalId != null ? terminalId : "TOTEM_DEFAULT";
        threshold = threshold != null ? threshold : 0.65;
    }
}
