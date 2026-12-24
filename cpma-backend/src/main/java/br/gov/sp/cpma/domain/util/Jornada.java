package br.gov.sp.cpma.domain.util;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Horarios de um dia de trabalho, na hora local do relogio (sem fuso e sem turno noturno).
 * Qualquer horario pode faltar (null). O total segue contracts/horas-turnos.json.
 */
public record Jornada(LocalTime inicio, LocalTime almoco, LocalTime volta, LocalTime saida) {

    private record Turno(LocalTime de, LocalTime ate) {
        boolean completo() {
            return de != null && ate != null && ate.isAfter(de);
        }

        int minutos() {
            return (int) Duration.between(de, ate).toMinutes();
        }

        boolean sobrepoe(Turno outro) {
            return de.isBefore(outro.ate) && outro.de.isBefore(ate);
        }
    }

    /** Minutos trabalhados: soma exata dos turnos, sem arredondar. */
    public int minutos() {
        return turnos().stream().mapToInt(Turno::minutos).sum();
    }

    /** Os horarios informados seguem a ordem do dia; so o almoco e a volta podem coincidir. */
    public boolean emOrdem() {
        LocalTime voltaDepoisDoAlmoco = volta != null && volta.equals(almoco) ? null : volta;
        LocalTime anterior = null;
        for (LocalTime horario : new LocalTime[]{inicio, almoco, voltaDepoisDoAlmoco, saida}) {
            if (horario == null) {
                continue;
            }
            if (anterior != null && !horario.isAfter(anterior)) {
                return false;
            }
            anterior = horario;
        }
        return true;
    }

    /**
     * Almoco sem volta com saida, ou volta sem almoco com entrada (B54): um dos turnos ficaria pela metade e o
     * outro nao contaria. So a manha (entrada e almoco) ou so a tarde (volta e saida) continuam valendo.
     */
    public boolean almocoIncompleto() {
        return (almoco != null && volta == null && saida != null) || (volta != null && almoco == null && inicio != null);
    }

    public boolean sobrepoe(Jornada outra) {
        return turnos().stream().anyMatch(t -> outra.turnos().stream().anyMatch(t::sobrepoe));
    }

    /** Entrada->almoco e volta->saida; sem nenhum dos dois completo, vale entrada->saida. */
    private List<Turno> turnos() {
        List<Turno> turnos = new ArrayList<>(List.of(new Turno(inicio, almoco), new Turno(volta, saida)));
        turnos.removeIf(t -> !t.completo());
        if (turnos.isEmpty()) {
            Turno continuo = new Turno(inicio, saida);
            return continuo.completo() ? List.of(continuo) : List.of();
        }
        return turnos;
    }
}
