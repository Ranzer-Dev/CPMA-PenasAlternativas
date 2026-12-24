package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.service.SaudeDoBanco;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** B61: o status pergunta ao banco em vez de dizer "UP" fixo. */
class SaudeDoBancoTest {

    @Test
    @DisplayName("Banco que devolve 1 responde; erro de acesso ou outro valor nao")
    void respondeSoComUm() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
        assertTrue(new SaudeDoBanco(jdbc).responde());

        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(null);
        assertFalse(new SaudeDoBanco(jdbc).responde());

        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenThrow(new DataAccessResourceFailureException("fora"));
        assertFalse(new SaudeDoBanco(jdbc).responde());
    }
}
