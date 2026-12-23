package br.gov.sp.cpma.domain.service;

import org.springframework.data.domain.PageRequest;
import br.gov.sp.cpma.domain.repository.EventoAdministrativoRepository;
import br.gov.sp.cpma.api.dto.EventoAdministrativoDTO;
import br.gov.sp.cpma.api.dto.EstatisticasAuditoriaDTO;
import br.gov.sp.cpma.api.dto.LogAuditoriaDTO;
import br.gov.sp.cpma.domain.entity.LogAcessoApenado;
import br.gov.sp.cpma.domain.entity.MetodoAcesso;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Arrays;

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
        String termoNormalizado = termo != null ? termo.trim().toLowerCase(Locale.ROOT) : "";
        return logAcessoRepository.buscar(
                        Boolean.TRUE.equals(apenasFalhas) ? Boolean.FALSE : null,
                        termoNormalizado.isEmpty() ? "" : "%" + escaparLike(termoNormalizado) + "%",
                        metodosComCodigoQueContem(termoNormalizado),
                        PageRequest.of(0, limite != null && limite > 0 ? limite : LIMITE_PADRAO))
                .stream()
                .map(this::converterParaDto)
                .toList();
    }

    /** O termo vale como texto: {@code !}, {@code %} e {@code _} sao escapados com {@code !} (ESCAPE da consulta). */
    static String escaparLike(String termo) {
        return termo.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    /** Metodos cujo codigo contem o termo (ja em minusculas); a busca pelo metodo compara o codigo que a tela mostra. */
    private static List<MetodoAcesso> metodosComCodigoQueContem(String termo) {
        return Arrays.stream(MetodoAcesso.values())
                .filter(m -> m.getCodigo().toLowerCase(Locale.ROOT).contains(termo))
                .toList();
    }

    /** Conta no banco; falha biometrica segue a mesma regra do nivel de risco CRITICO. */
    @Transactional(readOnly = true)
    public EstatisticasAuditoriaDTO obterEstatisticas() {
        long total = logAcessoRepository.count();
        long sucessos = logAcessoRepository.countBySucesso(true);
        long falhas = total - sucessos;
        long falhasBiometricas = logAcessoRepository.contarFalhasBiometricas(false, METODOS_BIOMETRICOS);
        return new EstatisticasAuditoriaDTO(total, sucessos, falhas, falhasBiometricas, falhas - falhasBiometricas);
    }

    private static final List<MetodoAcesso> METODOS_BIOMETRICOS =
            Arrays.stream(MetodoAcesso.values()).filter(MetodoAcesso::isBiometrico).toList();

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
