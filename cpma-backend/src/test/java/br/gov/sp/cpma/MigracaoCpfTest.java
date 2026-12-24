package br.gov.sp.cpma;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A V6 deixa so numeros no CPF do apenado e nao junta cadastros sozinha. Usa um esquema proprio, apagado no fim. */
@TesteComBanco
class MigracaoCpfTest {

    private static final String ESQUEMA = "teste_migracao_cpf";

    private JdbcTemplate banco;
    private DriverManagerDataSource conexao;

    @BeforeEach
    void bancoNaVersao5() {
        String url = BancoDeTeste.url();
        conexao = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?") + "currentSchema=" + ESQUEMA,
                BancoDeTeste.usuario(), BancoDeTeste.senha());
        banco = new JdbcTemplate(conexao);
        apagarEsquema();
        migrarAte("5");
        banco.execute("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES ('1', now(), 1, 'a', 'x')");
    }

    @AfterEach
    void apagarEsquema() {
        banco.execute("DROP SCHEMA IF EXISTS " + ESQUEMA + " CASCADE");
    }

    @Test
    @DisplayName("Tira pontos, traco e espacos; o que nao tem 11 numeros fica como esta")
    void normaliza() {
        apenados("529.982.247-25", "11144477735", " 714287938-60 ", "123.456", "sem cpf");

        migrarAte("6");

        assertEquals(List.of("52998224725", "11144477735", "71428793860", "123.456", "sem cpf"), cpfs());
    }

    @Test
    @DisplayName("CPF de dois cadastros interrompe a migracao, lista os ids sem mostrar o CPF e nada muda")
    void duplicados() {
        apenados("529.982.247-25", "111.444.777-35", "52998224725", "529982247-25");

        String erro = assertThrows(FlywayException.class, () -> migrarAte("6")).getMessage();

        assertTrue(erro.contains("1, 3, 4"), erro);
        assertFalse(erro.contains("52998224725") || erro.contains("529.982.247-25"), erro);
        assertEquals(List.of("529.982.247-25", "111.444.777-35", "52998224725", "529982247-25"), cpfs());
    }

    private void migrarAte(String versao) {
        Flyway.configure().dataSource(conexao).schemas(ESQUEMA).target(versao).load().migrate();
    }

    private void apenados(String... cpfs) {
        for (String cpf : cpfs) {
            banco.update("INSERT INTO usuario (cpf, codigo, criado_em, nome, fk_administrador_id_admin) VALUES (?, '1a', now(), 'u', 1)", cpf);
        }
    }

    private List<String> cpfs() {
        return banco.queryForList("SELECT cpf FROM usuario ORDER BY id_usuario", String.class);
    }
}
