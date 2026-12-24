package br.gov.sp.cpma.domain.service;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;

/** Se o banco esta respondendo agora; usado pelo GET /totem/status (B61). */
@Service
public class SaudeDoBanco {

    private final JdbcTemplate jdbc;

    public SaudeDoBanco(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code SELECT 1}; a espera por conexao e limitada por spring.datasource.hikari.connection-timeout. */
    public boolean responde() {
        try {
            return Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class));
        } catch (DataAccessException e) {
            return false;
        }
    }
}
