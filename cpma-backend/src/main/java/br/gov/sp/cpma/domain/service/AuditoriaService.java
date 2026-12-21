package br.gov.sp.cpma.domain.service;

import org.springframework.data.domain.PageRequest;
import br.gov.sp.cpma.domain.repository.EventoAdministrativoRepository;
import br.gov.sp.cpma.api.dto.EventoAdministrativoDTO;
import br.gov.sp.cpma.api.dto.EstatisticasAuditoriaDTO;
import br.gov.sp.cpma.api.dto.LogAuditoriaDTO;
import br.gov.sp.cpma.domain.entity.LogAcessoApenado;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

@Service
public class AuditoriaService {

    private final LogAcessoApenadoRepository logAcessoRepository;

    private final EventoAdministrativoRepository eventoRepository;

    /** Ate 500 eventos por vez; sem limite informado, os 150 mais recentes. */
    @Transactional(readOnly = true)
    public List<EventoAdministrativoDTO> listarEventos(Integer limite) {
        int quantos = limite != null && limite > 0 ? Math.min(limite, 500) : LIMITE_PADRAO;
        return eventoRepository.findAllByOrderByDataHoraDescIdEventoDesc(PageRequest.of(0, quantos)).stream()
                .map(EventoAdministrativoDTO::de)
                .toList();
    }

    public AuditoriaService(LogAcessoApenadoRepository logAcessoRepository, EventoAdministrativoRepository eventoRepository) {
        this.eventoRepository = eventoRepository;
        this.logAcessoRepository = logAcessoRepository;
    }

    private static final int LIMITE_PADRAO = 150;

    @Transactional(readOnly = true)
    public List<LogAuditoriaDTO> listarLogs(Integer limite, String termo, Boolean apenasFalhas) {
        List<LogAcessoApenado> logs = Boolean.TRUE.equals(apenasFalhas)
                ? logAcessoRepository.findBySucessoOrderByDataHoraDesc(false)
                : logAcessoRepository.findAllByOrderByDataHoraDesc();
        String termoNormalizado = termo != null ? termo.trim().toLowerCase(Locale.ROOT) : "";

        return logs.stream()
                .filter(log -> contemTermo(log, termoNormalizado))
                .limit(limite != null && limite > 0 ? limite : LIMITE_PADRAO)
                .map(this::converterParaDto)
                .toList();
    }

    /** O termo (ja em minusculas) aparece no nome ou CPF do apenado, no codigo tentado, na mensagem ou no metodo. */
    private static boolean contemTermo(LogAcessoApenado log, String termo) {
        if (termo.isEmpty()) {
            return true;
        }
        Usuario u = log.getUsuario();
        return Stream.of(
                        u != null ? u.getNome() : null,
                        u != null ? u.getCpf() : null,
                        log.getCodigoTentado(),
                        log.getMensagem(),
                        log.getMetodo() != null ? log.getMetodo().getCodigo() : null)
                .filter(Objects::nonNull)
                .anyMatch(campo -> campo.toLowerCase(Locale.ROOT).contains(termo));
    }

    @Transactional(readOnly = true)
    public EstatisticasAuditoriaDTO obterEstatisticas() {
        List<LogAcessoApenado> todos = logAcessoRepository.findAll();
        long total = todos.size();
        long sucessos = todos.stream().filter(LogAcessoApenado::isSucesso).count();
        long falhas = total - sucessos;

        long falhasBiometricas = todos.stream().filter(AuditoriaService::ehFalhaBiometrica).count();

        long falhasCodigo = Math.max(0, falhas - falhasBiometricas);

        return new EstatisticasAuditoriaDTO(total, sucessos, falhas, falhasBiometricas, falhasCodigo);
    }

    private LogAuditoriaDTO converterParaDto(LogAcessoApenado log) {
        LogAuditoriaDTO dto = new LogAuditoriaDTO();
        dto.setIdLog(log.getIdLog());
        dto.setDataHora(log.getDataHora());
        dto.setSucesso(log.isSucesso());
        dto.setMetodo(log.getMetodo() != null ? log.getMetodo().getCodigo() : null);
        dto.setCodigoTentado(log.getCodigoTentado());
        dto.setMensagem(log.getMensagem());

        Usuario u = log.getUsuario();
        if (u != null) {
            dto.setUsuarioId(u.getIdUsuario());
            dto.setUsuarioNome(u.getNome());
            dto.setUsuarioCpf(u.getCpf());
            dto.setUsuarioMatricula(u.getCodigo());
        }

        dto.setNivelRisco(nivelRisco(log));

        return dto;
    }

    /** NORMAL para sucesso; CRITICO para falha biometrica; ALERTA para as demais falhas. */
    private static String nivelRisco(LogAcessoApenado log) {
        if (log.isSucesso()) {
            return "NORMAL";
        }
        return ehFalhaBiometrica(log) ? "CRITICO" : "ALERTA";
    }

    /** Falha em que o rosto nao foi aceito: metodo biometrico ou mensagem que cita o rosto. */
    private static boolean ehFalhaBiometrica(LogAcessoApenado log) {
        if (log.isSucesso()) {
            return false;
        }
        String msg = log.getMensagem() != null ? log.getMensagem().toLowerCase(Locale.ROOT) : "";
        return (log.getMetodo() != null && log.getMetodo().isBiometrico())
                || msg.contains("biometric") || msg.contains("rosto");
    }
}
