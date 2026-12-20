package br.gov.sp.cpma;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Rodar os testes nunca pode alcancar o banco do sistema. Aqui so se analisa o endereco; nada conecta. */
class BancoDeTesteTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:postgresql://127.0.0.1:5432/cpma",
            "jdbc:postgresql://127.0.0.1/cpma",
            "jdbc:postgresql:cpma",
            "jdbc:postgresql://127.0.0.1:55432,127.0.0.1:5432/cpma",
            "jdbc:h2:mem:cpma"})
    @DisplayName("Recusa a porta do banco real, escrita ou implicita, e o que nao for PostgreSQL")
    void recusaBancoReal(String url) {
        assertThrows(IllegalStateException.class, () -> BancoDeTeste.recusarBancoReal(url));
    }

    @Test
    @DisplayName("Aceita um PostgreSQL em outra porta")
    void aceitaOutraPorta() {
        assertDoesNotThrow(() -> BancoDeTeste.recusarBancoReal("jdbc:postgresql://127.0.0.1:55432/cpma"));
    }

    @Test
    @DisplayName("O contexto dos testes ignora CPMA_DB_URL")
    void contextoIgnoraBancoDoSistema() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withSystemProperties("CPMA_DB_URL=jdbc:postgresql://sistema.invalid:1/real", "CPMA_TEST_DB_URL=jdbc:postgresql://teste.invalid:1/teste")
                .run(contexto -> assertEquals("jdbc:postgresql://teste.invalid:1/teste",
                        contexto.getEnvironment().getProperty("spring.datasource.url")));
    }
}
