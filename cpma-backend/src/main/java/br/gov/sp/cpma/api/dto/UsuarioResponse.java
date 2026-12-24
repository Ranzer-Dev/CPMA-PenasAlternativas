package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.domain.entity.Usuario;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.LocalDate;

public class UsuarioResponse {

    private Long idUsuario;
    private String codigo;
    private String nome;
    private String cpf;
    private LocalDate dataNascimento;
    private String endereco;
    private String bairro;
    private String cidade;
    private String cep;
    private String uf;
    private String nacionalidade;
    private String foto;
    private String observacao;
    private String telefone;
    private Instant criadoEm;
    private Integer versao;
    /** So no cadastro e na edicao, quando a foto foi gravada sem o servico facial conferir (B46). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String avisoFoto;

    public UsuarioResponse() {}

    public UsuarioResponse(Usuario usuario) {
        this.idUsuario = usuario.getIdUsuario();
        this.codigo = usuario.getCodigo();
        this.nome = usuario.getNome();
        this.cpf = usuario.getCpf();
        this.dataNascimento = usuario.getDataNascimento();
        this.endereco = usuario.getEndereco();
        this.bairro = usuario.getBairro();
        this.cidade = usuario.getCidade();
        this.cep = usuario.getCep();
        this.uf = usuario.getUf();
        this.nacionalidade = usuario.getNacionalidade();
        this.foto = usuario.getFoto();
        this.observacao = usuario.getObservacao();
        this.telefone = usuario.getTelefone();
        this.criadoEm = usuario.getCriadoEm();
        this.versao = usuario.getVersao();
    }

    public Long getIdUsuario() {
        return idUsuario;
    }

    public String getCodigo() {
        return codigo;
    }

    public String getNome() {
        return nome;
    }

    public String getCpf() {
        return cpf;
    }

    public LocalDate getDataNascimento() {
        return dataNascimento;
    }

    public String getEndereco() {
        return endereco;
    }

    public String getBairro() {
        return bairro;
    }

    public String getCidade() {
        return cidade;
    }

    public String getCep() {
        return cep;
    }

    public String getUf() {
        return uf;
    }

    public String getNacionalidade() {
        return nacionalidade;
    }

    public String getFoto() {
        return foto;
    }

    public String getObservacao() {
        return observacao;
    }

    public String getTelefone() {
        return telefone;
    }

    public Instant getCriadoEm() {
        return criadoEm;
    }

    public String getAvisoFoto() {
        return avisoFoto;
    }

    public void setAvisoFoto(String avisoFoto) {
        this.avisoFoto = avisoFoto;
    }

    public Integer getVersao() {
        return versao;
    }
}
