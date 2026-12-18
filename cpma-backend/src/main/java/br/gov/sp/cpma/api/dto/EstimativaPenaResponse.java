package br.gov.sp.cpma.api.dto;

import java.time.LocalDate;

public record EstimativaPenaResponse(Double tempoEstimadoMeses, LocalDate dataTerminoEstimada) {
}
