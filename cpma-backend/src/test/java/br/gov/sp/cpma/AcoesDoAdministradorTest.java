package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.service.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** B19: o que o administrador faz fica registrado, e quem fez vem do login, nunca do corpo do pedido. */
@SpringBootTest
@AutoConfigureMockMvc
@TesteComBanco
class AcoesDoAdministradorTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TokenService tokens;
    @Autowired
    private JdbcTemplate banco;
    @Autowired
    private ObjectMapper json;

    private Long logado;
    private Long outro;
    private Long tipo;
    private Long instituicao;

    @BeforeEach
    void preparar() {
        logado = id("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'Logado', 'x') RETURNING id_admin", UUID.randomUUID().toString());
        outro = id("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'Outro', 'x') RETURNING id_admin", UUID.randomUUID().toString());
        tipo = id("INSERT INTO \"tipo_de_instituição\" (criado_em, tipo) VALUES (now(), ?) RETURNING id_tipo", UUID.randomUUID().toString());
        instituicao = id("INSERT INTO instituicao (criado_em, nome, tipo) VALUES (now(), 'Escola', ?) RETURNING id_instituicao", tipo);
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM evento_administrativo WHERE id_admin IN (?, ?)", logado, outro);
        banco.update("DELETE FROM codigo_acesso_apenado WHERE fk_admin_id_admin IN (?, ?)", logado, outro);
        banco.update("DELETE FROM pena WHERE fk_usuario_id_usuario IN (SELECT id_usuario FROM usuario WHERE fk_administrador_id_admin IN (?, ?))", logado, outro);
        banco.update("DELETE FROM usuario WHERE fk_administrador_id_admin IN (?, ?)", logado, outro);
        banco.update("DELETE FROM instituicao WHERE id_instituicao = ?", instituicao);
        banco.update("DELETE FROM \"tipo_de_instituição\" WHERE id_tipo = ?", tipo);
        banco.update("DELETE FROM administrador WHERE id_admin IN (?, ?)", logado, outro);
    }

    @Test
    @DisplayName("Cadastro, edicao, pena e codigo do totem ficam registrados em nome de quem esta logado")
    void acoesRegistradas() throws Exception {
        JsonNode apenado = enviar(post("/usuarios"), Map.of("nome", "Jose", "cpf", "52998224725", "codigo", "1a", "adminId", outro));
        long idUsuario = apenado.get("idUsuario").asLong();
        assertEquals(logado, banco.queryForObject("SELECT fk_administrador_id_admin FROM usuario WHERE id_usuario = ?", Long.class, idUsuario));

        enviar(put("/usuarios/" + idUsuario), Map.of("nome", "Jose Pereira", "cpf", "52998224725", "codigo", "1a", "adminId", outro, "versao", 0));

        JsonNode pena = enviar(post("/penas"), Map.of("usuarioId", idUsuario, "instituicaoId", instituicao, "tipoPena", "PSC",
                "dataInicio", "2026-01-10", "horasSemanais", 8, "horasTotais", 100));
        long idPena = pena.get("idPena").asLong();
        enviar(put("/penas/" + idPena), Map.of("horasTotais", 120));

        JsonNode codigo = enviar(post("/totem/codigo-temporario"), Map.of("usuarioId", idUsuario, "adminId", outro, "minutosValidade", 60));
        assertEquals(logado, banco.queryForObject("SELECT fk_admin_id_admin FROM codigo_acesso_apenado WHERE fk_usuario_id_usuario = ?", Long.class, idUsuario));

        List<Map<String, Object>> eventos = banco.queryForList(
                "SELECT acao, id_admin, detalhes FROM evento_administrativo WHERE id_usuario = ? ORDER BY id_evento", idUsuario);
        assertEquals(List.of("APENADO_CADASTRADO", "APENADO_EDITADO", "PENA_CADASTRADA", "PENA_EDITADA", "CODIGO_TOTEM_GERADO"),
                eventos.stream().map(e -> e.get("acao")).toList());
        eventos.forEach(e -> assertEquals(logado, ((Number) e.get("id_admin")).longValue()));
        assertTrue(eventos.get(1).get("detalhes").toString().contains("nome Jose -> Jose Pereira"), eventos.get(1).toString());
        assertTrue(eventos.get(3).get("detalhes").toString().contains("120h no total"), eventos.get(3).toString());
        assertFalse(eventos.get(4).get("detalhes").toString().contains(codigo.get("codigo").asText()), "o numero do codigo ainda vale");

        JsonNode lista = json.readTree(mvc.perform(comToken(get("/auditoria/eventos"))).andReturn().getResponse().getContentAsString());
        assertEquals("CODIGO_TOTEM_GERADO", lista.get(0).get("acao").asText());
        assertEquals("Logado", lista.get(0).get("adminNome").asText());
    }

    private JsonNode enviar(MockHttpServletRequestBuilder pedido, Map<String, Object> corpo) throws Exception {
        var resposta = mvc.perform(comToken(pedido).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corpo)))
                .andReturn().getResponse();
        assertTrue(resposta.getStatus() < 300, resposta.getStatus() + " " + resposta.getContentAsString());
        return json.readTree(resposta.getContentAsString());
    }

    private MockHttpServletRequestBuilder comToken(MockHttpServletRequestBuilder pedido) {
        return pedido.header("Authorization", "Bearer " + tokens.gerarTokenAdmin(logado, "x", "Logado", 1));
    }

    private Long id(String sql, Object... valores) {
        return banco.queryForObject(sql, Long.class, valores);
    }
}
