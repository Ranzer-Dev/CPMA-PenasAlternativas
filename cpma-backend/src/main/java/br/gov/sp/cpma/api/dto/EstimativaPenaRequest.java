package br.gov.sp.cpma.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record EstimativaPenaRequest(
        @NotNull(message = "Horas totais sao obrigatorias")
        @Min(value = 1, message = "Horas totais devem ser maiores que zero")
        Integer horasTotais,
        @NotNull(message = "Horas semanais sao obrigatorias")
        @Min(value = 1, message = "Horas semanais devem ser maiores que zero")
        Integer horasSemanais,
        @NotNull(message = "Data de inicio e obrigatoria")
        LocalDate dataInicio) {
}
