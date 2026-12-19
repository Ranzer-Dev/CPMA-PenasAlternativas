package br.gov.sp.cpma.domain.entity;

import br.gov.sp.cpma.domain.util.Jornada;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(name = "RegistroDeTrabalho")
public class RegistroDeTrabalho {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_registro")
    private Long idRegistro;

    @Column(name = "data_trabalho", nullable = false)
    private LocalDate dataTrabalho;

    @Column(name = "minutos_cumpridos", nullable = false)
    private Integer minutosCumpridos;

    @Column(name = "atividades")
    private String atividades;

    @Column(name = "horario_inicio")
    private LocalTime horarioInicio;

    @Column(name = "horario_almoco")
    private LocalTime horarioAlmoco;

    @Column(name = "horario_volta")
    private LocalTime horarioVolta;

    @Column(name = "horario_saida")
    private LocalTime horarioSaida;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_pena_id_pena", nullable = false)
    private Pena pena;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_instituicao_id_instituicao")
    private Instituicao instituicao;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    @PrePersist
    public void prePersist() {
        if (this.criadoEm == null) {
            this.criadoEm = Instant.now();
        }
    }

    public Jornada jornada() {
        return new Jornada(horarioInicio, horarioAlmoco, horarioVolta, horarioSaida);
    }

    public Long getIdRegistro() {
        return idRegistro;
    }

    public void setIdRegistro(Long idRegistro) {
        this.idRegistro = idRegistro;
    }

    public LocalDate getDataTrabalho() {
        return dataTrabalho;
    }

    public void setDataTrabalho(LocalDate dataTrabalho) {
        this.dataTrabalho = dataTrabalho;
    }

    public Integer getMinutosCumpridos() {
        return minutosCumpridos;
    }

    public void setMinutosCumpridos(Integer minutosCumpridos) {
        this.minutosCumpridos = minutosCumpridos;
    }

    public String getAtividades() {
        return atividades;
    }

    public void setAtividades(String atividades) {
        this.atividades = atividades;
    }

    public LocalTime getHorarioInicio() {
        return horarioInicio;
    }

    public void setHorarioInicio(LocalTime horarioInicio) {
        this.horarioInicio = horarioInicio;
    }

    public LocalTime getHorarioAlmoco() {
        return horarioAlmoco;
    }

    public void setHorarioAlmoco(LocalTime horarioAlmoco) {
        this.horarioAlmoco = horarioAlmoco;
    }

    public LocalTime getHorarioVolta() {
        return horarioVolta;
    }

    public void setHorarioVolta(LocalTime horarioVolta) {
        this.horarioVolta = horarioVolta;
    }

    public LocalTime getHorarioSaida() {
        return horarioSaida;
    }

    public void setHorarioSaida(LocalTime horarioSaida) {
        this.horarioSaida = horarioSaida;
    }

    public Pena getPena() {
        return pena;
    }

    public void setPena(Pena pena) {
        this.pena = pena;
    }

    public Instituicao getInstituicao() {
        return instituicao;
    }

    public void setInstituicao(Instituicao instituicao) {
        this.instituicao = instituicao;
    }

    public Instant getCriadoEm() {
        return criadoEm;
    }

    public void setCriadoEm(Instant criadoEm) {
        this.criadoEm = criadoEm;
    }
}
