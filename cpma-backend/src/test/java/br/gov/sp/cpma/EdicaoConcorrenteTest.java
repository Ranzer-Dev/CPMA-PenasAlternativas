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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** B59: salvar um formulario aberto antes de outra alteracao nao desfaz essa alteracao. */
@SpringBootTest
@AutoConfigureMockMvc
@TesteComBanco
class EdicaoConcorrenteTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TokenService tokens;
    @Autowired
    private JdbcTemplate banco;
    @Autowired
    private ObjectMapper json;

    private Long admin;
    private Long tipo;
    private Long instituicao;
    private long apenado;

    @BeforeEach
    void preparar() throws Exception {
        String unico = UUID.randomUUID().toString();
        admin = id("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin", unico);
        tipo = id("INSERT INTO \"tipo_de_instituição\" (criado_em, tipo) VALUES (now(), ?) RETURNING id_tipo", unico);
        instituicao = id("INSERT INTO instituicao (criado_em, nome, tipo) VALUES (now(), 'Escola', ?) RETURNING id_instituicao", tipo);
        JsonNode criado = corpo(enviar(post("/usuarios"), ficha("Jose", null)));
        apenado = criado.get("idUsuario").asLong();
        assertEquals(0, criado.get("versao").asInt());
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM pena WHERE fk_usuario_id_usuario = ?", apenado);
        banco.update("DELETE FROM usuario WHERE fk_administrador_id_admin = ?", admin);
        banco.update("DELETE FROM instituicao WHERE id_instituicao = ?", instituicao);
        banco.update("DELETE FROM \"tipo_de_instituição\" WHERE id_tipo = ?", tipo);
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    @Test
    @DisplayName("Dois formularios abertos na versao 0: o primeiro grava, o segundo recebe 409 e nada muda")
    void segundoFormularioRecusado() throws Exception {
        MockHttpServletResponse primeiro = enviar(put("/usuarios/" + apenado), ficha("Jose Pereira", 0));
        assertEquals(200, primeiro.getStatus(), primeiro.getContentAsString());
        assertEquals(1, corpo(primeiro).get("versao").asInt());

        MockHttpServletResponse segundo = enviar(put("/usuarios/" + apenado), ficha("Jose Antigo", 0));

        assertEquals(409, segundo.getStatus(), segundo.getContentAsString());
        assertEquals("EDICAO_DESATUALIZADA", corpo(segundo).get("code").asText());
        assertEquals("Jose Pereira", banco.queryForObject("SELECT nome FROM usuario WHERE id_usuario = ?", String.class, apenado));
        assertEquals(1, corpo(enviar(get("/usuarios"), null)).findValues("versao").stream()
                .filter(v -> v.asInt() == 1).count());
    }

    @Test
    @DisplayName("O cadastro de uma pena troca o codigo: o formulario aberto antes e recusado e o codigo novo fica")
    void penaCadastradaDepois() throws Exception {
        Map<String, Object> semPena = ficha("Jose", 0);
        semPena.put("codigo", "sem pena");
        assertEquals(200, enviar(put("/usuarios/" + apenado), semPena).getStatus());
        MockHttpServletResponse pena = enviar(post("/penas"), Map.of("usuarioId", apenado, "instituicaoId", instituicao, "tipoPena", "PSC",
                "dataInicio", "2026-01-05", "horasSemanais", 8, "horasTotais", 100, "chaveIdempotencia", UUID.randomUUID().toString()));
        assertEquals(201, pena.getStatus(), pena.getContentAsString());
        String codigoNovo = banco.queryForObject("SELECT codigo FROM usuario WHERE id_usuario = ?", String.class, apenado);

        assertEquals("1a", codigoNovo);
        MockHttpServletResponse antigo = enviar(put("/usuarios/" + apenado), ficha("Jose", 1));

        assertEquals(409, antigo.getStatus(), antigo.getContentAsString());
        assertEquals(codigoNovo, banco.queryForObject("SELECT codigo FROM usuario WHERE id_usuario = ?", String.class, apenado));
    }

    @Test
    @DisplayName("Edicao sem a versao e recusada: sem ela nao da para saber se o formulario esta atualizado")
    void semVersao() throws Exception {
        MockHttpServletResponse resposta = enviar(put("/usuarios/" + apenado), ficha("Jose", null));

        assertEquals(422, resposta.getStatus(), resposta.getContentAsString());
        assertTrue(resposta.getContentAsString().contains("versao"), resposta.getContentAsString());
    }

    private Map<String, Object> ficha(String nome, Integer versao) {
        Map<String, Object> corpo = new LinkedHashMap<>(Map.of("nome", nome, "cpf", "52998224725", "codigo", "1a", "adminId", admin));
        if (versao != null) {
            corpo.put("versao", versao);
        }
        return corpo;
    }

    private MockHttpServletResponse enviar(MockHttpServletRequestBuilder pedido, Object corpo) throws Exception {
        pedido.header("Authorization", "Bearer " + tokens.gerarTokenAdmin(admin, "x", "a", 1));
        if (corpo != null) {
            pedido.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corpo));
        }
        return mvc.perform(pedido).andReturn().getResponse();
    }

    private JsonNode corpo(MockHttpServletResponse resposta) throws Exception {
        return json.readTree(resposta.getContentAsString());
    }

    private Long id(String sql, Object... valores) {
        return banco.queryForObject(sql, Long.class, valores);
    }
}
