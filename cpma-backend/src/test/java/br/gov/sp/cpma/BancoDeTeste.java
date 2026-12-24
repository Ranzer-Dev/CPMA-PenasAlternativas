package br.gov.sp.cpma;

import org.postgresql.Driver;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Properties;

/**
 * Banco descartavel dos testes de integracao, em CPMA_TEST_DB_URL. Nunca usa CPMA_DB_URL, que e o banco do sistema.
 * Sem a variavel, os testes de banco sao pulados; com ela errada, falham em vez de passar sem testar.
 */
public final class BancoDeTeste {

    private static final String PORTA_DO_BANCO_REAL = "5432";

    private BancoDeTeste() {
    }

    /** Condicao de {@link TesteComBanco}. */
    static boolean configurado() throws SQLException {
        String url = url();
        if (url == null || url.isBlank()) {
            return false;
        }
        recusarBancoReal(url);
        DriverManager.setLoginTimeout(5);
        try (Connection conexao = DriverManager.getConnection(url, usuario(), senha())) {
            return true;
        }
    }

    static void recusarBancoReal(String url) {
        Properties partes = Driver.parseURL(url, new Properties());
        if (partes == null) {
            throw new IllegalStateException("CPMA_TEST_DB_URL nao e um endereco JDBC do PostgreSQL");
        }
        if (Arrays.asList(partes.getProperty("PGPORT", PORTA_DO_BANCO_REAL).split(",")).contains(PORTA_DO_BANCO_REAL)) {
            throw new IllegalStateException("CPMA_TEST_DB_URL aponta para a porta 5432, a do banco real. Use um PostgreSQL descartavel em outra porta");
        }
    }

    static String url() {
        return System.getenv("CPMA_TEST_DB_URL");
    }

    static String usuario() {
        return System.getenv().getOrDefault("CPMA_TEST_DB_USER", "postgres");
    }

    static String senha() {
        return System.getenv().getOrDefault("CPMA_TEST_DB_PASS", "postgres");
    }
}
