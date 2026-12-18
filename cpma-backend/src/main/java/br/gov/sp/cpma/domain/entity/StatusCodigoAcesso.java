package br.gov.sp.cpma.domain.entity;

/**
 * Situacao de um codigo de acesso do apenado. Gravado como texto na coluna
 * {@code status} com o nome da constante.
 */
public enum StatusCodigoAcesso {
    /** Pode ser usado no 2FA do Totem. */
    ATIVO,
    /** Ja consumido por um acesso com biometria confirmada. */
    USADO,
    /** Substituido por um codigo mais novo do mesmo apenado. */
    CANCELADO,
    /** Usado apenas pelo sistema legado; o sistema atual confere a data de expiracao. */
    EXPIRADO
}
