package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.domain.entity.TipoInstituicao;

import java.time.LocalDateTime;

public record TipoInstituicaoResponse(Long idTipo, String tipo, LocalDateTime criadoEm) {

    public TipoInstituicaoResponse(TipoInstituicao t) {
        this(t.getIdTipo(), t.getTipo(), t.getCriadoEm());
    }
}
