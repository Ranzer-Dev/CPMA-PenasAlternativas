package br.gov.sp.cpma.api.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code terminalId} ausente vale "TOTEM_DEFAULT". */
public record ValidarCodigoEtapa1Request(
        @NotBlank(message = "O codigo de acesso e obrigatorio.") @Size(max = 20, message = "O codigo de acesso tem 6 digitos.")
        @JsonAlias({"codigoAcesso", "codigo"})
        String codigo,
        String terminalId) {

    public ValidarCodigoEtapa1Request {
        terminalId = terminalId != null ? terminalId : "TOTEM_DEFAULT";
    }
}
