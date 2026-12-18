package br.gov.sp.cpma.api.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;

public class CadastroRegistroTrabalhoRequest {

    /** Horario HH:mm (ou HH:mm:ss), 00:00 a 23:59. Vazio equivale a nao informado. */
    public static final String FORMATO_HORARIO = "^$|^([01]\\d|2[0-3]):[0-5]\\d(:[0-5]\\d)?$";
    private static final String MENSAGEM_HORARIO = "Horario invalido: use HH:mm entre 00:00 e 23:59";

    @NotNull(message = "ID da pena e obrigatorio")
    private Long penaId;

    private Long instituicaoId;

    @NotNull(message = "Data de trabalho e obrigatoria")
    private LocalDate dataTrabalho;

    private Double horasCumpridas;
    private String atividades;
    @Pattern(regexp = FORMATO_HORARIO, message = MENSAGEM_HORARIO)
    private String horarioInicio;
    @Pattern(regexp = FORMATO_HORARIO, message = MENSAGEM_HORARIO)
    private String horarioAlmoco;
    @Pattern(regexp = FORMATO_HORARIO, message = MENSAGEM_HORARIO)
    private String horarioVolta;
    @Pattern(regexp = FORMATO_HORARIO, message = MENSAGEM_HORARIO)
    private String horarioSaida;

    public Long getPenaId() { return penaId; }
    public void setPenaId(Long penaId) { this.penaId = penaId; }
    public Long getInstituicaoId() { return instituicaoId; }
    public void setInstituicaoId(Long instituicaoId) { this.instituicaoId = instituicaoId; }
    public LocalDate getDataTrabalho() { return dataTrabalho; }
    public void setDataTrabalho(LocalDate dataTrabalho) { this.dataTrabalho = dataTrabalho; }
    public Double getHorasCumpridas() { return horasCumpridas; }
    public void setHorasCumpridas(Double horasCumpridas) { this.horasCumpridas = horasCumpridas; }
    public String getAtividades() { return atividades; }
    public void setAtividades(String atividades) { this.atividades = atividades; }
    public String getHorarioInicio() { return horarioInicio; }
    public void setHorarioInicio(String horarioInicio) { this.horarioInicio = horarioInicio; }
    public String getHorarioAlmoco() { return horarioAlmoco; }
    public void setHorarioAlmoco(String horarioAlmoco) { this.horarioAlmoco = horarioAlmoco; }
    public String getHorarioVolta() { return horarioVolta; }
    public void setHorarioVolta(String horarioVolta) { this.horarioVolta = horarioVolta; }
    public String getHorarioSaida() { return horarioSaida; }
    public void setHorarioSaida(String horarioSaida) { this.horarioSaida = horarioSaida; }
}
