package br.gov.sp.cpma;

import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.util.LimiteDeTentativas;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LimiteDeTentativasTest {

    @Test
    @DisplayName("Bloqueia no maximo, libera quando a janela termina e esquece quando acerta")
    void janela() {
        Clock relogio = mock(Clock.class);
        Instant inicio = Clock.fixed(Instant.parse("2026-01-10T12:00:00Z"), ZoneOffset.UTC).instant();
        when(relogio.instant()).thenReturn(inicio);
        LimiteDeTentativas limite = new LimiteDeTentativas(2, Duration.ofMinutes(5), relogio);

        limite.registrarErro("a");
        assertDoesNotThrow(() -> limite.exigirLivre("a"));
        limite.registrarErro("a");
        assertThrows(DomainException.class, () -> limite.exigirLivre("a"));
        assertDoesNotThrow(() -> limite.exigirLivre("b"));

        when(relogio.instant()).thenReturn(inicio.plusSeconds(299));
        assertThrows(DomainException.class, () -> limite.exigirLivre("a"));
        when(relogio.instant()).thenReturn(inicio.plusSeconds(300));
        assertDoesNotThrow(() -> limite.exigirLivre("a"));

        limite.registrarErro("a");
        limite.registrarErro("a");
        limite.esquecer("a");
        assertDoesNotThrow(() -> limite.exigirLivre("a"));
    }
}
