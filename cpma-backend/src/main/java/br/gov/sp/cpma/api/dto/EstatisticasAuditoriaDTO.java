package br.gov.sp.cpma.api.dto;

public record EstatisticasAuditoriaDTO(
        long totalLogs, long totalSucessos, long totalFalhas, long falhasBiometricas, long falhasCodigo) {
}
