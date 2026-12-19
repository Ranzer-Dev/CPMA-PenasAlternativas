package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.domain.entity.TipoInstituicao;

import java.time.Instant;

public record TipoInstituicaoResponse(Long idTipo, String tipo, Instant criadoEm) {

    public TipoInstituicaoResponse(TipoInstituicao t) {
        this(t.getIdTipo(), t.getTipo(), t.getCriadoEm());
    }
}
