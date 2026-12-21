package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.entity.AcaoAdministrativa;
import br.gov.sp.cpma.domain.entity.EventoAdministrativo;
import br.gov.sp.cpma.domain.repository.EventoAdministrativoRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.time.Clock;
import java.util.Optional;

/**
 * Grava em evento_administrativo o que cada administrador fez (B19). Quem fez vem sempre do token, que o
 * AdminAuthFilter pos na requisicao, e nunca do corpo do pedido.
 */
@Service
public class RegistroDeEventos {

    private final EventoAdministrativoRepository eventos;
    private final Clock relogio;

    public RegistroDeEventos(EventoAdministrativoRepository eventos, Clock relogio) {
        this.eventos = eventos;
        this.relogio = relogio;
    }

    /** O administrador do token desta requisicao. Vazio so fora de uma rota do painel (testes de servico). */
    public Optional<AdminAutenticado> adminDaRequisicao() {
        RequestAttributes atributos = RequestContextHolder.getRequestAttributes();
        if (atributos == null) {
            return Optional.empty();
        }
        return Optional.ofNullable((AdminAutenticado) atributos.getAttribute(AdminAutenticado.ATRIBUTO, RequestAttributes.SCOPE_REQUEST));
    }

    /** Pelo administrador do token. Sem ele, nao ha a quem atribuir e nada e gravado. */
    public void registrar(AcaoAdministrativa acao, Long idUsuario, Long idPena, String detalhes) {
        adminDaRequisicao().ifPresent(admin -> registrar(admin.id(), admin.nome(), acao, idUsuario, idPena, detalhes));
    }

    /** Quando quem fez e conhecido por outro caminho, como a troca de senha, que nao usa token. */
    public void registrar(Long idAdmin, String adminNome, AcaoAdministrativa acao, Long idUsuario, Long idPena, String detalhes) {
        eventos.save(new EventoAdministrativo(relogio.instant(), acao, idAdmin, adminNome == null ? "-" : adminNome,
                idUsuario, idPena, detalhes == null ? "" : detalhes));
    }
}
