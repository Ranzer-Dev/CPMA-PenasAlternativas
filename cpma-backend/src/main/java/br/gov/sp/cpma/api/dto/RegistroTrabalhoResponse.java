package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.domain.entity.RegistroDeTrabalho;
import br.gov.sp.cpma.domain.util.CalculadoraExecucaoPenal;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public class RegistroTrabalhoResponse {

    private Long idRegistro;
    private Long penaId;
    private Long instituicaoId;
    private String instituicaoNome;
    private LocalDate dataTrabalho;
    private Integer minutosCumpridos;
    /** Horas decimais, so para leitura: o valor exato e minutosCumpridos. */
    private Double horasCumpridas;
    private String atividades;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime horarioInicio;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime horarioAlmoco;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime horarioVolta;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime horarioSaida;
    private Instant criadoEm;

    public RegistroTrabalhoResponse() {}

    public RegistroTrabalhoResponse(RegistroDeTrabalho r) {
        this.idRegistro = r.getIdRegistro();
        if (r.getPena() != null) {
            this.penaId = r.getPena().getIdPena();
        }
        if (r.getInstituicao() != null) {
            this.instituicaoId = r.getInstituicao().getIdInstituicao();
            this.instituicaoNome = r.getInstituicao().getNome();
        }
        this.dataTrabalho = r.getDataTrabalho();
        this.minutosCumpridos = r.getMinutosCumpridos();
        this.horasCumpridas = CalculadoraExecucaoPenal.converterMinutosParaHoras(r.getMinutosCumpridos());
        this.atividades = r.getAtividades();
        this.horarioInicio = r.getHorarioInicio();
        this.horarioAlmoco = r.getHorarioAlmoco();
        this.horarioVolta = r.getHorarioVolta();
        this.horarioSaida = r.getHorarioSaida();
        this.criadoEm = r.getCriadoEm();
    }

    public Long getIdRegistro() { return idRegistro; }
    public void setIdRegistro(Long idRegistro) { this.idRegistro = idRegistro; }
    public Long getPenaId() { return penaId; }
    public void setPenaId(Long penaId) { this.penaId = penaId; }
    public Long getInstituicaoId() { return instituicaoId; }
    public void setInstituicaoId(Long instituicaoId) { this.instituicaoId = instituicaoId; }
    public String getInstituicaoNome() { return instituicaoNome; }
    public void setInstituicaoNome(String instituicaoNome) { this.instituicaoNome = instituicaoNome; }
    public LocalDate getDataTrabalho() { return dataTrabalho; }
    public void setDataTrabalho(LocalDate dataTrabalho) { this.dataTrabalho = dataTrabalho; }
    public Integer getMinutosCumpridos() { return minutosCumpridos; }
    public void setMinutosCumpridos(Integer minutosCumpridos) { this.minutosCumpridos = minutosCumpridos; }
    public Double getHorasCumpridas() { return horasCumpridas; }
    public void setHorasCumpridas(Double horasCumpridas) { this.horasCumpridas = horasCumpridas; }
    public String getAtividades() { return atividades; }
    public void setAtividades(String atividades) { this.atividades = atividades; }
    public LocalTime getHorarioInicio() { return horarioInicio; }
    public void setHorarioInicio(LocalTime horarioInicio) { this.horarioInicio = horarioInicio; }
    public LocalTime getHorarioAlmoco() { return horarioAlmoco; }
    public void setHorarioAlmoco(LocalTime horarioAlmoco) { this.horarioAlmoco = horarioAlmoco; }
    public LocalTime getHorarioVolta() { return horarioVolta; }
    public void setHorarioVolta(LocalTime horarioVolta) { this.horarioVolta = horarioVolta; }
    public LocalTime getHorarioSaida() { return horarioSaida; }
    public void setHorarioSaida(LocalTime horarioSaida) { this.horarioSaida = horarioSaida; }
    public Instant getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Instant criadoEm) { this.criadoEm = criadoEm; }
}
