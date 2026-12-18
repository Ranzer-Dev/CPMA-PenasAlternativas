package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.api.dto.EstatisticasAuditoriaDTO;
import br.gov.sp.cpma.api.dto.LogAuditoriaDTO;
import br.gov.sp.cpma.domain.entity.LogAcessoApenado;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class AuditoriaService {

    private final LogAcessoApenadoRepository logAcessoRepository;

    public AuditoriaService(LogAcessoApenadoRepository logAcessoRepository) {
        this.logAcessoRepository = logAcessoRepository;
    }

    @Transactional(readOnly = true)
    public List<LogAuditoriaDTO> listarLogs(Integer limite, String termo, Boolean apenasFalhas) {
        List<LogAcessoApenado> logs;
        if (Boolean.TRUE.equals(apenasFalhas)) {
            logs = logAcessoRepository.findBySucessoOrderByDataHoraDesc(false);
        } else {
            logs = logAcessoRepository.findAllByOrderByDataHoraDesc();
        }

        String termoLower = termo != null ? termo.trim().toLowerCase(Locale.ROOT) : "";

        return logs.stream()
                .filter(log -> {
                    if (termoLower.isEmpty()) {
                        return true;
                    }
                    String nome = log.getUsuario() != null && log.getUsuario().getNome() != null ? log.getUsuario().getNome().toLowerCase(Locale.ROOT) : "";
                    String cpf = log.getUsuario() != null && log.getUsuario().getCpf() != null ? log.getUsuario().getCpf().toLowerCase(Locale.ROOT) : "";
                    String codigoTentado = log.getCodigoTentado() != null ? log.getCodigoTentado().toLowerCase(Locale.ROOT) : "";
                    String mensagem = log.getMensagem() != null ? log.getMensagem().toLowerCase(Locale.ROOT) : "";
                    String metodo = log.getMetodo() != null ? log.getMetodo().getCodigo().toLowerCase(Locale.ROOT) : "";

                    return nome.contains(termoLower) || cpf.contains(termoLower) || codigoTentado.contains(termoLower) || mensagem.contains(termoLower) || metodo.contains(termoLower);
                })
                .limit(limite != null && limite > 0 ? limite : 150)
                .map(this::converterParaDto)
                .toList();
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
