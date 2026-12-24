package br.gov.sp.cpma.domain.entity;

import jakarta.persistence.*;

import java.time.Instant;

/** Quem fez, quando, o que e sobre quem. So se insere: guarda ids e textos, nao vinculos, para sobreviver a exclusoes. */
@Entity
@Table(name = "evento_administrativo")
public class EventoAdministrativo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_evento")
    private Long idEvento;

    @Column(name = "data_hora", nullable = false, updatable = false)
    private Instant dataHora;

    @Enumerated(EnumType.STRING)
    @Column(name = "acao", nullable = false, updatable = false)
    private AcaoAdministrativa acao;

    @Column(name = "id_admin", nullable = false, updatable = false)
    private Long idAdmin;

    @Column(name = "admin_nome", nullable = false, updatable = false)
    private String adminNome;

    @Column(name = "id_usuario", updatable = false)
    private Long idUsuario;

    @Column(name = "id_pena", updatable = false)
    private Long idPena;

    @Column(name = "detalhes", nullable = false, updatable = false)
    private String detalhes;

    protected EventoAdministrativo() {
    }

    public EventoAdministrativo(Instant dataHora, AcaoAdministrativa acao, Long idAdmin, String adminNome,
                                Long idUsuario, Long idPena, String detalhes) {
        this.dataHora = dataHora;
        this.acao = acao;
        this.idAdmin = idAdmin;
        this.adminNome = adminNome;
        this.idUsuario = idUsuario;
        this.idPena = idPena;
        this.detalhes = detalhes;
    }

    public Long getIdEvento() { return idEvento; }
    public Instant getDataHora() { return dataHora; }
    public AcaoAdministrativa getAcao() { return acao; }
    public Long getIdAdmin() { return idAdmin; }
    public String getAdminNome() { return adminNome; }
    public Long getIdUsuario() { return idUsuario; }
    public Long getIdPena() { return idPena; }
    public String getDetalhes() { return detalhes; }
}
