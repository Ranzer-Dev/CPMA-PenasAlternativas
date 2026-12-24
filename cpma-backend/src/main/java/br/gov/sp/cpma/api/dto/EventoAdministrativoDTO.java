package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.domain.entity.EventoAdministrativo;

import java.time.Instant;

/** Item de GET /auditoria/eventos: o que um administrador fez (B19). */
public record EventoAdministrativoDTO(Long idEvento, Instant dataHora, String acao, Long idAdmin, String adminNome,
                                      Long idUsuario, Long idPena, String detalhes) {

    public static EventoAdministrativoDTO de(EventoAdministrativo e) {
        return new EventoAdministrativoDTO(e.getIdEvento(), e.getDataHora(), e.getAcao().name(), e.getIdAdmin(), e.getAdminNome(),
                e.getIdUsuario(), e.getIdPena(), e.getDetalhes());
    }
}
