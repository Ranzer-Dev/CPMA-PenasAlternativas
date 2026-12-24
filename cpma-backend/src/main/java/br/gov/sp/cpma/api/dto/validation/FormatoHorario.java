package br.gov.sp.cpma.api.dto.validation;

/** Formato aceito para horarios recebidos pela API (usado com {@code @Pattern}). */
public final class FormatoHorario {

    /**
     * Jornada: so HH:mm, de 00:00 a 23:59. Vazio equivale a nao informado. Segundos sao recusados:
     * a minutagem os descartaria e 08:00:30 a 12:00 contaria 239 min (B57).
     */
    public static final String REGEX_JORNADA = "^$|^([01]\\d|2[0-3]):[0-5]\\d$";

    /**
     * Horario de atendimento da instituicao: HH:mm ou HH:mm:ss. E texto informativo, nao entra em
     * minutos, e o que ja foi gravado com segundos volta igual numa edicao.
     */
    public static final String REGEX = "^$|^([01]\\d|2[0-3]):[0-5]\\d(:[0-5]\\d)?$";

    public static final String MENSAGEM = "Horario invalido: use HH:mm entre 00:00 e 23:59";

    private FormatoHorario() {
    }
}
