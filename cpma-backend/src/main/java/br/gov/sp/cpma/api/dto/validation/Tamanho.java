package br.gov.sp.cpma.api.dto.validation;

/** Limites das colunas de texto (VARCHAR) e a mensagem de quando passam (B60). */
public final class Tamanho {

    public static final int TEXTO = 255;
    public static final int CEP = 10;
    public static final int UF = 2;
    public static final String MENSAGEM = "Use no maximo {max} caracteres.";

    private Tamanho() {
    }
}
