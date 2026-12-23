package br.gov.sp.cpma;

import br.gov.sp.cpma.api.security.LimiteDeRegistros;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** B71: quantos bloqueios cada origem grava por minuto. */
class LimiteDeRegistrosTest {

    /** Relogio que o teste adianta. */
    static final class RelogioDeTeste extends Clock {
        Instant agora = Instant.parse("2026-12-23T10:00:00Z");
        void andar(Duration d) { agora = agora.plus(d); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return agora; }
    }

    private static long aceitos(LimiteDeRegistros limite, String origem, int tentativas) {
        return IntStream.range(0, tentativas).filter(i -> limite.podeRegistrar(origem)).count();
    }

    @Test
    @DisplayName("Cada origem grava ate o limite no minuto; outra origem tem a sua cota")
    void cotaPorOrigem() {
        LimiteDeRegistros limite = new LimiteDeRegistros(new RelogioDeTeste(), 5, 100);

        assertEquals(5, aceitos(limite, "10.0.0.1", 20));
        assertEquals(5, aceitos(limite, "10.0.0.2", 20));
    }

    @Test
    @DisplayName("No minuto seguinte a cota volta; dentro do mesmo minuto, nao")
    void minutoSeguinte() {
        RelogioDeTeste relogio = new RelogioDeTeste();
        LimiteDeRegistros limite = new LimiteDeRegistros(relogio, 2, 100);
        assertEquals(2, aceitos(limite, "10.0.0.1", 5));

        relogio.andar(Duration.ofSeconds(59));
        assertFalse(limite.podeRegistrar("10.0.0.1"));

        relogio.andar(Duration.ofSeconds(1));
        assertEquals(2, aceitos(limite, "10.0.0.1", 5));
    }

    @Test
    @DisplayName("Muitas origens no mesmo minuto: a partir do teto, origem nova nao grava")
    void tetoDeOrigens() {
        LimiteDeRegistros limite = new LimiteDeRegistros(new RelogioDeTeste(), 5, 3);
        assertTrue(limite.podeRegistrar("a"));
        assertTrue(limite.podeRegistrar("b"));
        assertTrue(limite.podeRegistrar("c"));

        assertFalse(limite.podeRegistrar("d"));
        assertTrue(limite.podeRegistrar("a"), "quem ja estava continua com a cota");
    }
}
