package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.api.dto.validation.Tamanho;
import jakarta.validation.constraints.Size;
import br.gov.sp.cpma.api.dto.validation.FormatoHorario;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;

/** So os horarios: as horas cumpridas sao sempre calculadas pelo servidor. */
public class CadastroRegistroTrabalhoRequest {

    @NotNull(message = "ID da pena e obrigatorio")
    private Long penaId;

    private Long instituicaoId;

    @NotNull(message = "Data de trabalho e obrigatoria")
    private LocalDate dataTrabalho;

    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String atividades;
    @Pattern(regexp = FormatoHorario.REGEX_JORNADA, message = FormatoHorario.MENSAGEM)
    private String horarioInicio;
    @Pattern(regexp = FormatoHorario.REGEX_JORNADA, message = FormatoHorario.MENSAGEM)
    private String horarioAlmoco;
    @Pattern(regexp = FormatoHorario.REGEX_JORNADA, message = FormatoHorario.MENSAGEM)
    private String horarioVolta;
    @Pattern(regexp = FormatoHorario.REGEX_JORNADA, message = FormatoHorario.MENSAGEM)
    private String horarioSaida;

    public Long getPenaId() { return penaId; }
    public void setPenaId(Long penaId) { this.penaId = penaId; }
    public Long getInstituicaoId() { return instituicaoId; }
    public void setInstituicaoId(Long instituicaoId) { this.instituicaoId = instituicaoId; }
    public LocalDate getDataTrabalho() { return dataTrabalho; }
    public void setDataTrabalho(LocalDate dataTrabalho) { this.dataTrabalho = dataTrabalho; }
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
