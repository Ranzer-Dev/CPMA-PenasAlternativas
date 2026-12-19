package br.gov.sp.cpma.api.dto;

import java.time.LocalDateTime;

public record CodigoAcessoResponse(
        String codigo, Long usuarioId, String usuarioNome,
        LocalDateTime dataGeracao, LocalDateTime dataExpiracao, String status) {
}
