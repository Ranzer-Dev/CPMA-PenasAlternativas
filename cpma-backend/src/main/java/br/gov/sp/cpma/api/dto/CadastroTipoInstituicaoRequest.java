package br.gov.sp.cpma.api.dto;

import br.gov.sp.cpma.api.dto.validation.Tamanho;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotBlank;

public record CadastroTipoInstituicaoRequest(
        @NotBlank(message = "Tipo e obrigatorio") @Size(max = Tamanho.TEXTO, message = Tamanho.MENSAGEM) String tipo) {
}
