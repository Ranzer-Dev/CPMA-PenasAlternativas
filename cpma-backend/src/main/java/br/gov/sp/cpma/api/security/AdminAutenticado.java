package br.gov.sp.cpma.api.security;

/** Administrador do token da requisicao. Quem fez a acao vem sempre daqui, nunca do corpo do pedido. */
public record AdminAutenticado(Long id, String nome) {

    /** Atributo da requisicao preenchido pelo {@link AdminAuthFilter} quando o token e ADMIN. */
    public static final String ATRIBUTO = "adminAutenticado";
}
