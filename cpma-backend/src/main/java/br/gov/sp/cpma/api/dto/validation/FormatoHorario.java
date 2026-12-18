package br.gov.sp.cpma.api.dto.validation;

/** Formato aceito para horarios recebidos pela API (usado com {@code @Pattern}). */
public final class FormatoHorario {

    /** HH:mm (ou HH:mm:ss), de 00:00 a 23:59. Vazio equivale a nao informado. */
    public static final String REGEX = "^$|^([01]\\d|2[0-3]):[0-5]\\d(:[0-5]\\d)?$";

    public static final String MENSAGEM = "Horario invalido: use HH:mm entre 00:00 e 23:59";

    private FormatoHorario() {
    }
}
