package br.gov.sp.cpma.api.dto;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Item de GET /usuarios: os dados do apenado sem a foto, que pode ter megabytes e vem so pelo id
 * (GET /usuarios/{id}). temFoto diz se ha uma (B45).
 */
public record UsuarioListaResponse(
        Long idUsuario,
        String codigo,
        String nome,
        String cpf,
        LocalDate dataNascimento,
        String endereco,
        String bairro,
        String cidade,
        String cep,
        String uf,
        String nacionalidade,
        String observacao,
        String telefone,
        Instant criadoEm,
        boolean temFoto,
        Integer versao
) {
}
