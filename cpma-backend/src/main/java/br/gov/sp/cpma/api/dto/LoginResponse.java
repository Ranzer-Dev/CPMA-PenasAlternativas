package br.gov.sp.cpma.api.dto;

public record LoginResponse(Long adminId, String nome, String cpf, Integer nivelPermissao, String token) {
}
