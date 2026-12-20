package br.gov.sp.cpma.api.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;

/** O limiar do rosto e do servidor (TotemService). */
public record ReconhecimentoFacialRequest(
        @NotBlank(message = "A foto capturada e obrigatoria.")
        @JsonAlias({"fotoBase64", "fotoCapturadaBase64"})
        String fotoCapturadaBase64) {
}
