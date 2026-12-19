package br.gov.sp.cpma.api.dto;

import java.time.Instant;

public record CodigoAcessoResponse(
        String codigo, Long usuarioId, String usuarioNome,
        Instant dataGeracao, Instant dataExpiracao, String status) {
}
