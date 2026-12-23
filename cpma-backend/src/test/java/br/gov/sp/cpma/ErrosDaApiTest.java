package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.service.TokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Com o banco de verdade: erro do banco ou parametro errado responde com o status certo, sem mostrar SQL nem CPF. */
@SpringBootTest
@AutoConfigureMockMvc
@TesteComBanco
@ExtendWith(OutputCaptureExtension.class)
class ErrosDaApiTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TokenService tokens;
    @Autowired
    private JdbcTemplate banco;

    private Long admin;
    private Long tipo;
    private Long daPena;
    private Long soDaJornada;
    private Long usuario;
    private Long pena;

    @BeforeEach
    void criarPena() {
        String unico = UUID.randomUUID().toString();
        admin = inserir("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin", unico);
        tipo = inserir("INSERT INTO \"tipo_de_instituição\" (criado_em, tipo) VALUES (now(), ?) RETURNING id_tipo", unico);
        daPena = inserir("INSERT INTO instituicao (criado_em, nome, tipo) VALUES (now(), 'i', ?) RETURNING id_instituicao", tipo);
        soDaJornada = inserir("INSERT INTO instituicao (criado_em, nome, tipo) VALUES (now(), 'j', ?) RETURNING id_instituicao", tipo);
        usuario = inserir("INSERT INTO usuario (cpf, codigo, criado_em, nome, fk_administrador_id_admin) VALUES (?, 'novo', now(), 'u', ?) RETURNING id_usuario", unico, admin);
        pena = inserir("INSERT INTO pena (criado_em, data_inicio, horas_semanais, horas_totais, tempo_pena, tipo_pena, fk_instituicao_id_instituicao, fk_usuario_id_usuario) "
                + "VALUES (now(), '2026-01-10', 8, 100, 3, 'PSC', ?, ?) RETURNING id_pena", daPena, usuario);
        banco.update("INSERT INTO registro_de_trabalho (criado_em, data_trabalho, minutos_cumpridos, fk_instituicao_id_instituicao, fk_pena_id_pena) "
                + "VALUES (now(), '2026-01-12', 60, ?, ?)", soDaJornada, pena);
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM registro_de_trabalho WHERE fk_pena_id_pena = ?", pena);
        banco.update("DELETE FROM pena WHERE id_pena = ?", pena);
        banco.update("DELETE FROM usuario WHERE id_usuario = ?", usuario);
        banco.update("DELETE FROM instituicao WHERE tipo = ?", tipo);
        banco.update("DELETE FROM \"tipo_de_instituição\" WHERE id_tipo = ?", tipo);
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    @Test
    @DisplayName("Id, limite ou mes que nao existe e erro de quem pediu (400)")
    void parametroInvalido() throws Exception {
        for (String rota : new String[] {
                "/penas/abc", "/usuarios/abc", "/instituicoes/99999999999999999999", "/auditoria/logs?limite=x",
                "/registros-trabalho/pena/" + pena + "/mes/2026/13", "/registros-trabalho/pena/" + pena + "/mes/2026/0"}) {
            assertErro(rota, 400, "INVALID_PARAMETER", pedir(get(rota)));
        }
    }

    @Test
    @DisplayName("Instituicao usada so em jornadas nao e excluida: 409, e o motivo vai para o log")
    void itemEmUso(CapturedOutput saida) throws Exception {
        assertErro("excluir", 409, "RECORD_IN_USE", pedir(delete("/instituicoes/" + soDaJornada)));
        assertTrue(saida.getAll().contains("SQLState 23503"));
        assertEquals(1, banco.queryForObject("SELECT count(*) FROM instituicao WHERE id_instituicao = ?", Integer.class, soDaJornada));
    }

    @Test
    @DisplayName("Texto maior do que o banco aceita responde 422 antes de chegar ao banco (B60; o 22001 do banco tem teste no GlobalExceptionHandlerTest)")
    void textoLongoDemais() throws Exception {
        String corpo = "{\"nome\":\"" + "n".repeat(300) + "\",\"tipoId\":" + tipo + ",\"cidade\":\"V\",\"uf\":\"SP\"}";
        assertErro("cadastrar", 422, "VALIDATION_FAILED", pedir(post("/instituicoes").contentType(MediaType.APPLICATION_JSON).content(corpo)));
    }

    @Test
    @DisplayName("A excecao de duplicidade, que vai para o log, nao traz o CPF")
    void cpfForaDoLog() {
        String cpf = banco.queryForObject("SELECT cpf FROM usuario WHERE id_usuario = ?", String.class, usuario);
        DataIntegrityViolationException ex = assertThrows(DataIntegrityViolationException.class,
                () -> banco.update("INSERT INTO usuario (cpf, codigo, criado_em, nome, fk_administrador_id_admin) VALUES (?, 'x', now(), 'u', ?)", cpf, admin));
        assertFalse(ex.getMessage().contains(cpf), ex.getMessage());
    }

    private MockHttpServletResponse pedir(MockHttpServletRequestBuilder pedido) throws Exception {
        return mvc.perform(pedido.header("Authorization", "Bearer " + tokens.gerarTokenAdmin(admin, "x", "a", 1))).andReturn().getResponse();
    }

    private static void assertErro(String caso, int status, String codigo, MockHttpServletResponse resposta) throws Exception {
        String corpo = resposta.getContentAsString();
        assertEquals(status, resposta.getStatus(), caso + " -> " + corpo);
        assertTrue(corpo.contains("\"code\":\"" + codigo + "\""), caso + " -> " + corpo);
        assertFalse(corpo.matches("(?is).*(sql|insert into|delete from|constraint|java\\.).*"), caso + " -> " + corpo);
    }

    private Long inserir(String sql, Object... valores) {
        return banco.queryForObject(sql, Long.class, valores);
    }
}
