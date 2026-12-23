package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.api.dto.validation.Edicao;
import br.gov.sp.cpma.api.dto.validation.Tamanho;
import br.gov.sp.cpma.api.dto.validation.CpfValido;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public class CadastroUsuarioRequest {

    @NotBlank(message = "O nome e obrigatorio.")
    @Size(min = 3, max = 150, message = "O nome deve conter entre 3 e 150 caracteres.")
    private String nome;

    @NotBlank(message = "O CPF e obrigatorio.")
    @Size(min = 11, max = 14, message = "O CPF deve conter entre 11 e 14 caracteres.")
    @CpfValido
    private String cpf;

    @NotBlank(message = "O codigo do apenado e obrigatorio.")
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String codigo;

    private LocalDate dataNascimento;
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String endereco;
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String bairro;
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String cidade;
    @Size(max = Tamanho.CEP, message = Tamanho.MENSAGEM)
    private String cep;
    @Size(max = Tamanho.UF, message = Tamanho.MENSAGEM)
    private String uf;
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String nacionalidade;
    private String observacao;
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String telefone;
    private String foto;

    @NotNull(message = "O ID do administrador responsavel e obrigatorio.")
    private Long adminId;

    /** So na edicao: a versao que o formulario abriu (B59). */
    @NotNull(message = "Informe a versao do cadastro que o formulario abriu.", groups = Edicao.class)
    private Integer versao;

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getCpf() {
        return cpf;
    }

    public void setCpf(String cpf) {
        this.cpf = cpf;
    }

    public String getCodigo() {
        return codigo;
    }

    public void setCodigo(String codigo) {
        this.codigo = codigo;
    }

    public LocalDate getDataNascimento() {
        return dataNascimento;
    }

    public void setDataNascimento(LocalDate dataNascimento) {
        this.dataNascimento = dataNascimento;
    }

    public String getEndereco() {
        return endereco;
    }

    public void setEndereco(String endereco) {
        this.endereco = endereco;
    }

    public String getBairro() {
        return bairro;
    }

    public void setBairro(String bairro) {
        this.bairro = bairro;
    }

    public String getCidade() {
        return cidade;
    }

    public void setCidade(String cidade) {
        this.cidade = cidade;
    }

    public String getCep() {
        return cep;
    }

    public void setCep(String cep) {
        this.cep = cep;
    }

    public String getUf() {
        return uf;
    }

    public void setUf(String uf) {
        this.uf = uf;
    }

    public String getNacionalidade() {
        return nacionalidade;
    }

    public void setNacionalidade(String nacionalidade) {
        this.nacionalidade = nacionalidade;
    }

    public String getObservacao() {
        return observacao;
    }

    public void setObservacao(String observacao) {
        this.observacao = observacao;
    }

    public String getTelefone() {
        return telefone;
    }

    public void setTelefone(String telefone) {
        this.telefone = telefone;
    }

    public String getFoto() {
        return foto;
    }

    public void setFoto(String foto) {
        this.foto = foto;
    }

    public Long getAdminId() {
        return adminId;
    }

    public void setAdminId(Long adminId) {
        this.adminId = adminId;
    }

    public Integer getVersao() {
        return versao;
    }

    public void setVersao(Integer versao) {
        this.versao = versao;
    }
}
