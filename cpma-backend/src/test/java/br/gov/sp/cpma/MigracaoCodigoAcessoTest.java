package br.gov.sp.cpma;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** A V7 limpa os codigos de acesso acumulados e cria os indices unicos de ATIVO (B13). Esquema proprio, apagado no fim. */
@TesteComBanco
class MigracaoCodigoAcessoTest {

    private static final String ESQUEMA = "teste_migracao_codigo";

    private JdbcTemplate banco;
    private DriverManagerDataSource conexao;

    @BeforeEach
    void bancoNaVersao6() {
        String url = BancoDeTeste.url();
        conexao = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?") + "currentSchema=" + ESQUEMA,
                BancoDeTeste.usuario(), BancoDeTeste.senha());
        banco = new JdbcTemplate(conexao);
        apagarEsquema();
        Flyway.configure().dataSource(conexao).schemas(ESQUEMA).target("6").load().migrate();
        banco.execute("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES ('1', now(), 1, 'a', 'x')");
        banco.execute("INSERT INTO usuario (cpf, codigo, criado_em, nome, fk_administrador_id_admin) VALUES ('11111111111', '1a', now(), 'A', 1)");
        banco.execute("INSERT INTO usuario (cpf, codigo, criado_em, nome, fk_administrador_id_admin) VALUES ('22222222222', '1a', now(), 'B', 1)");
    }

    @AfterEach
    void apagarEsquema() {
        banco.execute("DROP SCHEMA IF EXISTS " + ESQUEMA + " CASCADE");
    }

    private void codigo(String numero, long usuario, String geradoHa, String validade, String status) {
        banco.update("INSERT INTO codigo_acesso_apenado (codigo, data_geracao, data_expiracao, status, fk_admin_id_admin, fk_usuario_id_usuario) "
                + "VALUES (?, now() - interval '" + geradoHa + "', now() + interval '" + validade + "', ?, 1, ?)", numero, status, usuario);
    }

    private List<String> situacao() {
        return banco.queryForList("SELECT codigo || ':' || status FROM codigo_acesso_apenado ORDER BY id_codigo_acesso", String.class);
    }

    @Test
    @DisplayName("Vencido vira EXPIRADO; do mesmo apenado e do mesmo numero fica so o ATIVO mais novo; USADO nao muda")
    void limpa() {
        codigo("100001", 1, "3 hours", "-1 hour", "ATIVO");   // vencido
        codigo("100002", 1, "2 hours", "1 hour", "ATIVO");    // mais velho do apenado A
        codigo("100003", 1, "1 hour", "1 hour", "ATIVO");     // mais novo do apenado A
        codigo("200001", 2, "2 hours", "1 hour", "ATIVO");    // B, mesmo numero de um codigo mais novo abaixo
        codigo("100003", 2, "10 minutes", "1 hour", "ATIVO"); // B, mesmo numero do A, mais novo
        codigo("100002", 2, "5 hours", "1 hour", "USADO");

        Flyway.configure().dataSource(conexao).schemas(ESQUEMA).target("7").load().migrate();

        assertEquals(List.of("100001:EXPIRADO", "100002:CANCELADO", "100003:CANCELADO", "200001:CANCELADO", "100003:ATIVO", "100002:USADO"),
                situacao());
    }

    @Test
    @DisplayName("Depois da V7, o banco recusa dois ATIVO para o mesmo apenado ou com o mesmo numero")
    void indices() {
        Flyway.configure().dataSource(conexao).schemas(ESQUEMA).target("7").load().migrate();
        codigo("300001", 1, "1 minute", "1 hour", "ATIVO");

        assertThrows(DataIntegrityViolationException.class, () -> codigo("300002", 1, "1 minute", "1 hour", "ATIVO"));
        assertThrows(DataIntegrityViolationException.class, () -> codigo("300001", 2, "1 minute", "1 hour", "ATIVO"));
        codigo("300001", 2, "1 minute", "1 hour", "USADO");
    }
}
