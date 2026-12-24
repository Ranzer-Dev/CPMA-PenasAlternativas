package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.domain.util.CalculadoraExecucaoPenal;

/** Os minutos sao o valor exato e decidem o status; as horas decimais sao so para leitura. */
public class ResumoCumprimentoResponse {

    private Long penaId;
    private Long usuarioId;
    private String usuarioNome;
    private Integer horasTotais;
    private Double horasCumpridas;
    private Double horasRestantes;
    private Long minutosCumpridos;
    private Long minutosRestantes;
    private Double percentualConcluido;
    private String status;

    public ResumoCumprimentoResponse() {}

    public ResumoCumprimentoResponse(Long penaId, Long usuarioId, String usuarioNome, Integer horasTotais, long minutosCumpridos) {
        this.penaId = penaId;
        this.usuarioId = usuarioId;
        this.usuarioNome = usuarioNome;
        this.horasTotais = horasTotais != null ? horasTotais : 0;
        this.minutosCumpridos = minutosCumpridos;
        this.minutosRestantes = Math.max(0, this.horasTotais * 60L - minutosCumpridos);
        this.horasCumpridas = CalculadoraExecucaoPenal.converterMinutosParaHoras(this.minutosCumpridos);
        this.horasRestantes = CalculadoraExecucaoPenal.converterMinutosParaHoras(this.minutosRestantes);
        this.percentualConcluido = CalculadoraExecucaoPenal.calcularPercentualCumprido(this.horasTotais * 60.0, minutosCumpridos);
        this.status = CalculadoraExecucaoPenal.penaCumprida(this.horasTotais, minutosCumpridos) ? "CONCLUIDA" : "EM_CUMPRIMENTO";
    }

    public Long getPenaId() { return penaId; }
    public void setPenaId(Long penaId) { this.penaId = penaId; }
    public Long getUsuarioId() { return usuarioId; }
    public void setUsuarioId(Long usuarioId) { this.usuarioId = usuarioId; }
    public String getUsuarioNome() { return usuarioNome; }
    public void setUsuarioNome(String usuarioNome) { this.usuarioNome = usuarioNome; }
    public Integer getHorasTotais() { return horasTotais; }
    public void setHorasTotais(Integer horasTotais) { this.horasTotais = horasTotais; }
    public Double getHorasCumpridas() { return horasCumpridas; }
    public void setHorasCumpridas(Double horasCumpridas) { this.horasCumpridas = horasCumpridas; }
    public Double getHorasRestantes() { return horasRestantes; }
    public void setHorasRestantes(Double horasRestantes) { this.horasRestantes = horasRestantes; }
    public Long getMinutosCumpridos() { return minutosCumpridos; }
    public void setMinutosCumpridos(Long minutosCumpridos) { this.minutosCumpridos = minutosCumpridos; }
    public Long getMinutosRestantes() { return minutosRestantes; }
    public void setMinutosRestantes(Long minutosRestantes) { this.minutosRestantes = minutosRestantes; }
    public Double getPercentualConcluido() { return percentualConcluido; }
    public void setPercentualConcluido(Double percentualConcluido) { this.percentualConcluido = percentualConcluido; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
