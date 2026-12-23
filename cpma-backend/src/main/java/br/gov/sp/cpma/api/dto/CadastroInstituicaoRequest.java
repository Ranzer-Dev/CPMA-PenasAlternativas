package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.api.dto.validation.Tamanho;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public class CadastroInstituicaoRequest {

    @NotBlank(message = "Nome da instituicao e obrigatorio")
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String nome;

    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String endereco;
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String cidade;
    @Size(max = Tamanho.UF, message = Tamanho.MENSAGEM)
    private String uf;
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String bairro;
    @Size(max = Tamanho.CEP, message = Tamanho.MENSAGEM)
    private String cep;
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String responsavel;
    @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM)
    private String telefone;

    @NotNull(message = "Tipo de instituicao e obrigatorio")
    private Long tipoId;

    @Valid
    private List<@NotNull(message = "Disponibilidade vazia na lista.") DisponibilidadeDTO> disponibilidades;

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public String getEndereco() { return endereco; }
    public void setEndereco(String endereco) { this.endereco = endereco; }
    public String getCidade() { return cidade; }
    public void setCidade(String cidade) { this.cidade = cidade; }
    public String getUf() { return uf; }
    public void setUf(String uf) { this.uf = uf; }
    public String getBairro() { return bairro; }
    public void setBairro(String bairro) { this.bairro = bairro; }
    public String getCep() { return cep; }
    public void setCep(String cep) { this.cep = cep; }
    public String getResponsavel() { return responsavel; }
    public void setResponsavel(String responsavel) { this.responsavel = responsavel; }
    public String getTelefone() { return telefone; }
    public void setTelefone(String telefone) { this.telefone = telefone; }
    public Long getTipoId() { return tipoId; }
    public void setTipoId(Long tipoId) { this.tipoId = tipoId; }
    public List<DisponibilidadeDTO> getDisponibilidades() { return disponibilidades; }
    public void setDisponibilidades(List<DisponibilidadeDTO> disponibilidades) { this.disponibilidades = disponibilidades; }
}
