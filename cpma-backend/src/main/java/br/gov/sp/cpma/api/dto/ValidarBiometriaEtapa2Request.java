package br.gov.sp.cpma.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code terminalId} ausente vale "TOTEM_DEFAULT". O limiar do rosto e do servidor (TotemService). */
public record ValidarBiometriaEtapa2Request(
        @NotBlank(message = "O codigo de acesso e obrigatorio.") @Size(max = 20, message = "O codigo de acesso tem 6 digitos.") String codigo,
        @NotBlank(message = "A foto capturada e obrigatoria para a avaliacao biometrica.") String fotoCapturadaBase64,
        String terminalId) {

    public ValidarBiometriaEtapa2Request {
        terminalId = terminalId != null ? terminalId : "TOTEM_DEFAULT";
    }
}
