package br.gov.sp.cpma.domain.entity;

import java.util.Arrays;

/**
 * Como uma tentativa de acesso do apenado foi feita, gravado em
 * {@code LogAcessoApenado.metodo}. O texto gravado ({@link #getCodigo()}) e o
 * mesmo de sempre: alguns comecam com digito ("2FA_..."), por isso nao servem
 * de nome de constante.
 */
public enum MetodoAcesso {
    ETAPA1_CODIGO("2FA_ETAPA1_CODIGO", false),
    /** Etapa 2 recusada antes de comparar o rosto: codigo errado ou vencido, ou apenado sem foto. */
    ETAPA2_CODIGO("2FA_ETAPA2_CODIGO", false),
    ETAPA2_BIOMETRIA("2FA_ETAPA2_BIOMETRIA", true),
    /** O servico facial nao respondeu: ninguem teve o rosto recusado. */
    ETAPA2_FALHA_TECNICA("2FA_ETAPA2_FALHA_TECNICA", false),
    RECONHECIMENTO_FACIAL("RECONHECIMENTO_FACIAL", true),
    REDE_NAO_AUTORIZADA("REDE_NAO_AUTORIZADA", false),
    TERMINAL_NAO_AUTORIZADO("TERMINAL_NAO_AUTORIZADO", false),

    // Legados: existem no banco, o sistema atual nao grava mais.
    /** Rota POST /totem/validar-codigo, removida (codigo sem biometria). */
    CODIGO_ACESSO("CODIGO_ACESSO", false),
    /** Sistema legado (JavaFX). */
    CODIGO("CODIGO", false),
    /** Sistema legado (JavaFX). */
    FACIAL("FACIAL", true),

    /**
     * Texto do banco que o sistema nao conhece. So e lido, nunca gravado pelo sistema: com ele a auditoria
     * abre em vez de quebrar a listagem inteira (B63).
     */
    DESCONHECIDO("DESCONHECIDO", false);

    private final String codigo;
    private final boolean biometrico;

    MetodoAcesso(String codigo, boolean biometrico) {
        this.codigo = codigo;
        this.biometrico = biometrico;
    }

    /** Texto gravado no banco e enviado no JSON da auditoria. */
    public String getCodigo() {
        return codigo;
    }

    /** Tentativa que envolveu reconhecimento facial. */
    public boolean isBiometrico() {
        return biometrico;
    }

    public static MetodoAcesso deCodigo(String codigo) {
        return Arrays.stream(values())
                .filter(m -> m.codigo.equals(codigo))
                .findFirst()
                .orElse(DESCONHECIDO);
    }
}
