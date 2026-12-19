package br.gov.sp.cpma.api.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;

/** {@code threshold} ausente ou nao positivo vale 0.70. */
public record ReconhecimentoFacialRequest(
        @NotBlank(message = "A foto capturada e obrigatoria.")
        @JsonAlias({"fotoBase64", "fotoCapturadaBase64"})
        String fotoCapturadaBase64,
        Double threshold) {

    public ReconhecimentoFacialRequest {
        threshold = threshold != null && threshold > 0 ? threshold : 0.70;
    }
}
