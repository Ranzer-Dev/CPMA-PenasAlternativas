package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.util.PasswordHasher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Vetores conferidos com o hashlib do Python (SHA-256 em hexadecimal minusculo). */
public class PasswordHasherTest {

    private static final String HASH_ADMIN123 = "240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9";

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @CsvSource({
            "admin123,            240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9",
            "'',                  e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            "'senha com espaço ç', 004eb22e63ebc7bd58b3bf02c7e63361d9c4aabe8743f6fac8e6c0b38fc93834"
    })
    void hashEhSha256EmHexadecimal(String senha, String esperado) {
        assertEquals(esperado, PasswordHasher.hash(senha));
    }

    @Test
    @DisplayName("Confere a senha certa, aceitando hash em maiusculas ou com espacos nas pontas")
    void confereSenhaCerta() {
        assertTrue(PasswordHasher.matches("admin123", HASH_ADMIN123));
        assertTrue(PasswordHasher.matches("admin123", HASH_ADMIN123.toUpperCase()));
        assertTrue(PasswordHasher.matches("admin123", "  " + HASH_ADMIN123 + "\n"));
    }

    @Test
    @DisplayName("Recusa senha errada e valores nulos")
    void recusaSenhaErradaENulos() {
        assertFalse(PasswordHasher.matches("admin124", HASH_ADMIN123));
        assertFalse(PasswordHasher.matches(null, HASH_ADMIN123));
        assertFalse(PasswordHasher.matches("admin123", null));
    }
}
