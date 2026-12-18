package br.gov.sp.cpma.api.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;

/** {@code terminalId} ausente vale "TOTEM_DEFAULT". */
public record ValidarCodigoEtapa1Request(
        @NotBlank(message = "O codigo de acesso e obrigatorio.")
        @JsonAlias({"codigoAcesso", "codigo"})
        String codigo,
        String terminalId) {

    public ValidarCodigoEtapa1Request {
        terminalId = terminalId != null ? terminalId : "TOTEM_DEFAULT";
    }
}
