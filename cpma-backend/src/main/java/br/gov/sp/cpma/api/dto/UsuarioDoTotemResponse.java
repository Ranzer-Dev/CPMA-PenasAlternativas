package br.gov.sp.cpma.api.dto;

/**
 * GET /usuarios/{id} com a sessao do apenado (Totem): so o que o prontuario mostra. CPF ja mascarado,
 * sem endereco, telefone, nascimento nem a observacao interna do delegado (B17).
 * Contrato: contracts/prontuario-apenado.json.
 */
public record UsuarioDoTotemResponse(Long idUsuario, String codigo, String nome, String cpf, String foto) {

    public static UsuarioDoTotemResponse de(UsuarioResponse u) {
        return new UsuarioDoTotemResponse(u.getIdUsuario(), u.getCodigo(), u.getNome(), mascararCpf(u.getCpf()), u.getFoto());
    }

    /** "52998224725" vira "***.982.247-**". O que nao tem 11 numeros some por inteiro. */
    static String mascararCpf(String cpf) {
        String numeros = cpf == null ? "" : cpf.replaceAll("\\D", "");
        if (numeros.length() != 11) {
            return "***.***.***-**";
        }
        return "***." + numeros.substring(3, 6) + "." + numeros.substring(6, 9) + "-**";
    }
}
