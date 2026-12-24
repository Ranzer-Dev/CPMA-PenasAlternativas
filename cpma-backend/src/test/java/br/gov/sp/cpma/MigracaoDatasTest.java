package br.gov.sp.cpma;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A V2 converte os dados antigos sem mudar em silencio o total de ninguem. Usa um esquema proprio, apagado no fim. */
@TesteComBanco
class MigracaoDatasTest {

    private static final String ESQUEMA = "teste_migracao_datas";

    private JdbcTemplate banco;
    private DriverManagerDataSource conexao;

    @BeforeEach
    void bancoNaVersao1() {
        String url = BancoDeTeste.url();
        conexao = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?") + "currentSchema=" + ESQUEMA,
                BancoDeTeste.usuario(), BancoDeTeste.senha());
        banco = new JdbcTemplate(conexao);
        apagarEsquema();
        migrarAte("1");
        banco.execute("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES ('1', '2026-01-01', 1, 'a', 'x')");
        banco.execute("INSERT INTO \"tipo_de_instituição\" (criado_em, tipo) VALUES ('2026-01-01', 't')");
        banco.execute("INSERT INTO instituicao (criado_em, nome, tipo) VALUES ('2026-01-01', 'i', 1)");
        usuario("10", "1990-05-20");
        banco.execute("INSERT INTO pena (criado_em, data_inicio, horas_semanais, horas_totais, tempo_pena, tipo_pena, fk_instituicao_id_instituicao, fk_usuario_id_usuario) "
                + "VALUES ('2026-01-01', '2026-01-10', 8, 100, 3, 'PSC', 1, 1)");
    }

    @AfterEach
    void apagarEsquema() {
        banco.execute("DROP SCHEMA IF EXISTS " + ESQUEMA + " CASCADE");
    }

    @ParameterizedTest(name = "datas antigas em TEXT: {0}")
    @ValueSource(booleans = {false, true})
    void converteRegistros(boolean datasEmTexto) {
        if (datasEmTexto) {
            for (String coluna : List.of("registro_de_trabalho.data_trabalho", "registro_de_trabalho.criado_em",
                    "pena.data_inicio", "pena.data_termino", "pena.criado_em", "usuario.criado_em")) {
                String[] c = coluna.split("\\.");
                banco.execute("ALTER TABLE " + c[0] + " ALTER COLUMN " + c[1] + " TYPE TEXT");
            }
            banco.execute("ALTER TABLE registro_de_trabalho ALTER COLUMN horas_cumpridas TYPE REAL");
            banco.execute("ALTER TABLE registro_de_trabalho ALTER COLUMN criado_em SET DEFAULT to_char(now(), 'YYYY-MM-DD HH24:MI:SS')");
        }
        registro(8.33, "08:00", "12:20", "13:00", "17:00"); // 1: arredondamento -> exato
        registro(8.17, "08:00:00", "12:10", "13:00", "17:00"); // 2
        registro(3.5, "08:00", "12:00", "13:00", "17:00"); // 3: diverge dos horarios
        registro(4.0, null, "", null, null); // 4: sem horarios
        registro(4.0, "8h", null, null, "12:00"); // 5: horario ilegivel

        migrarAte("2");

        assertEquals(List.of(500, 490, 210, 240, 240),
                banco.queryForList("SELECT minutos_cumpridos FROM registro_de_trabalho ORDER BY id_registro", Integer.class));
        assertEquals(List.of("3 minutos_cumpridos 3.5 h", "4 minutos_cumpridos 4 h", "5 horario_inicio 8h", "5 minutos_cumpridos 4 h"),
                banco.queryForList("SELECT id_linha || ' ' || campo || ' ' || valor_anterior FROM migracao_datas_revisao ORDER BY 1", String.class));
        assertEquals("2026-01-15", banco.queryForObject("SELECT data_trabalho::text FROM registro_de_trabalho WHERE id_registro = 1", String.class));
        // 21h30 gravadas em Sao Paulo sao 00h30 UTC do dia seguinte
        assertEquals("2026-01-16 00:30:00",
                banco.queryForObject("SELECT (criado_em AT TIME ZONE 'UTC')::text FROM registro_de_trabalho WHERE id_registro = 1", String.class));
    }

    @Test
    @DisplayName("Nascimento: aceita ISO e dd/mm/aaaa; data impossivel vai para revisao")
    void converteNascimento() {
        usuario("11", "20/05/1990");
        usuario("12", "1990-02-30");
        usuario("13", "");

        migrarAte("2");

        assertEquals(java.util.Arrays.asList("1990-05-20", "1990-05-20", null, null),
                banco.queryForList("SELECT data_nascimento::text FROM usuario ORDER BY id_usuario", String.class));
        assertEquals(List.of("1990-02-30"), banco.queryForList("SELECT valor_anterior FROM migracao_datas_revisao", String.class));
    }

    @Test
    @DisplayName("Data obrigatoria ilegivel interrompe a migracao e nada muda")
    void dataObrigatoriaInvalidaDesfazTudo() {
        banco.execute("ALTER TABLE pena ALTER COLUMN data_inicio TYPE TEXT");
        banco.execute("UPDATE pena SET data_inicio = 'ontem'");

        FlywayException erro = assertThrows(FlywayException.class, () -> migrarAte("2"));

        // B98 (L05-11): a falha tem de ser a data 'ontem' (ilegivel vira nulo e o NOT NULL recusa), nao qualquer erro
        assertTrue(erro.getMessage().contains("column \"data_inicio\" of relation \"pena\" contains null values"), erro.getMessage());
        assertEquals("1", banco.queryForObject("SELECT max(version) FROM " + ESQUEMA + ".flyway_schema_history WHERE success", String.class));
        assertEquals("ontem", banco.queryForObject("SELECT data_inicio FROM pena", String.class));
        assertEquals("character varying", banco.queryForObject("SELECT data_type FROM information_schema.columns "
                + "WHERE table_schema = ? AND table_name = 'usuario' AND column_name = 'data_nascimento'", String.class, ESQUEMA));
    }

    private void migrarAte(String versao) {
        Flyway.configure().dataSource(conexao).schemas(ESQUEMA).target(versao).load().migrate();
    }

    private void usuario(String cpf, String nascimento) {
        banco.update("INSERT INTO usuario (cpf, codigo, criado_em, data_nascimento, nome, fk_administrador_id_admin) VALUES (?, ?, '2026-01-01', ?, 'u', 1)",
                cpf, cpf, nascimento);
    }

    private void registro(double horas, String inicio, String almoco, String volta, String saida) {
        banco.update("INSERT INTO registro_de_trabalho (criado_em, data_trabalho, horas_cumpridas, horario_inicio, horario_almoco, horario_volta, horario_saida, fk_pena_id_pena) "
                + "VALUES ('2026-01-15 21:30:00', '2026-01-15', ?, ?, ?, ?, ?, 1)", horas, inicio, almoco, volta, saida);
    }
}
