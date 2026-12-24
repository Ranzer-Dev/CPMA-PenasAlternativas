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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** B60: texto acima do que a coluna guarda, ou item nulo numa lista, e recusado com o nome do campo, e nunca vira erro 500. */
@SpringBootTest
@AutoConfigureMockMvc
@TesteComBanco
class TamanhoDosCamposTest {

    private static final String LONGO = "x".repeat(256);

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
    private Long usuario;
    private Long pena;

    @BeforeEach
    void preparar() {
        String unico = UUID.randomUUID().toString();
        admin = id("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin", unico);
        tipo = id("INSERT INTO \"tipo_de_instituição\" (criado_em, tipo) VALUES (now(), ?) RETURNING id_tipo", unico);
        instituicao = id("INSERT INTO instituicao (criado_em, nome, tipo) VALUES (now(), 'Escola', ?) RETURNING id_instituicao", tipo);
        usuario = id("INSERT INTO usuario (cpf, codigo, criado_em, nome, fk_administrador_id_admin) VALUES (?, '1a', now(), 'Jose', ?) RETURNING id_usuario", unico, admin);
        pena = id("INSERT INTO pena (criado_em, data_inicio, horas_semanais, horas_totais, tempo_pena, tipo_pena, fk_instituicao_id_instituicao, "
                + "fk_usuario_id_usuario) VALUES (now(), '2026-01-05', 8, 100, 3, 'PSC', ?, ?) RETURNING id_pena", instituicao, usuario);
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM registro_de_trabalho WHERE fk_pena_id_pena IN (SELECT id_pena FROM pena WHERE fk_usuario_id_usuario IN "
                + "(SELECT id_usuario FROM usuario WHERE fk_administrador_id_admin = ?))", admin);
        banco.update("DELETE FROM pena_instituicao WHERE fk_pena_id_pena IN (SELECT id_pena FROM pena WHERE fk_usuario_id_usuario IN "
                + "(SELECT id_usuario FROM usuario WHERE fk_administrador_id_admin = ?))", admin);
        banco.update("DELETE FROM pena WHERE fk_usuario_id_usuario IN (SELECT id_usuario FROM usuario WHERE fk_administrador_id_admin = ?)", admin);
        banco.update("DELETE FROM usuario WHERE fk_administrador_id_admin = ?", admin);
        banco.update("DELETE FROM disponibilidade_instituicao WHERE fk_instituicao_id_instituicao IN (SELECT id_instituicao FROM instituicao WHERE tipo = ?)", tipo);
        banco.update("DELETE FROM instituicao WHERE tipo = ?", tipo);
        banco.update("DELETE FROM \"tipo_de_instituição\" WHERE id_tipo = ?", tipo);
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    @Test
    @DisplayName("Apenado: texto longo demais em cada campo volta 422 com o nome do campo")
    void apenado() throws Exception {
        for (String campo : List.of("nome", "codigo", "endereco", "bairro", "cidade", "nacionalidade", "telefone")) {
            Map<String, Object> corpo = apenadoValido();
            corpo.put(campo, LONGO);
            assertRecusaNoCampo(campo, post("/usuarios"), corpo);
            assertRecusaNoCampo(campo, put("/usuarios/" + usuario), corpo);
        }
        Map<String, Object> corpo = apenadoValido();
        corpo.put("cep", "18000-000-00");
        corpo.put("uf", "SPX");
        assertRecusaNoCampo("cep", post("/usuarios"), corpo);
        assertRecusaNoCampo("uf", post("/usuarios"), corpo);
    }

    @Test
    @DisplayName("Pena: texto longo e outra instituicao nula sao recusados no cadastro e na edicao")
    void pena() throws Exception {
        Map<String, Object> corpo = penaValida();
        corpo.put("diasSemanaEHorariosDisponivel", LONGO);
        corpo.put("tipoPena", LONGO);
        assertRecusaNoCampo("diasSemanaEHorariosDisponivel", post("/penas"), corpo);
        assertRecusaNoCampo("tipoPena", post("/penas"), corpo);
        assertRecusaNoCampo("diasSemanaEHorariosDisponivel", put("/penas/" + pena), Map.of("diasSemanaEHorariosDisponivel", LONGO));

        List<Long> comNulo = new ArrayList<>();
        comNulo.add(instituicao);
        comNulo.add(null);
        Map<String, Object> lista = penaValida();
        lista.put("outrasInstituicoesIds", comNulo);
        assertRecusaNoCampo("outrasInstituicoesIds[1]", post("/penas"), lista);
        assertRecusaNoCampo("outrasInstituicoesIds[1]", put("/penas/" + pena), Map.of("outrasInstituicoesIds", comNulo));
    }

    @Test
    @DisplayName("Registro de trabalho: atividades longas demais voltam 422")
    void registro() throws Exception {
        assertRecusaNoCampo("atividades", post("/registros-trabalho"),
                Map.of("penaId", pena, "dataTrabalho", "2026-01-06", "horarioInicio", "08:00", "horarioSaida", "12:00", "atividades", LONGO));
    }

    @Test
    @DisplayName("Instituicao e tipo: texto longo, UF de 3 letras e disponibilidade nula voltam 422")
    void instituicao() throws Exception {
        Map<String, Object> corpo = new LinkedHashMap<>(Map.of("nome", LONGO, "tipoId", tipo, "uf", "SPX", "responsavel", LONGO));
        assertRecusaNoCampo("nome", post("/instituicoes"), corpo);
        assertRecusaNoCampo("uf", post("/instituicoes"), corpo);
        assertRecusaNoCampo("responsavel", put("/instituicoes/" + instituicao), corpo);

        List<Object> comNulo = new ArrayList<>();
        comNulo.add(null);
        assertRecusaNoCampo("disponibilidades[0]", post("/instituicoes"), Map.of("nome", "Horta", "tipoId", tipo, "disponibilidades", comNulo));
        assertRecusaNoCampo("disponibilidades[0].diaSemana", post("/instituicoes"),
                Map.of("nome", "Horta", "tipoId", tipo, "disponibilidades", List.of(Map.of("diaSemana", LONGO))));
        assertRecusaNoCampo("tipo", post("/instituicoes/tipos"), Map.of("tipo", LONGO));
    }

    @Test
    @DisplayName("No limite exato o texto e aceito")
    void noLimite() throws Exception {
        Map<String, Object> corpo = apenadoValido();
        corpo.put("endereco", "x".repeat(255));
        corpo.put("uf", "SP");
        assertTrue(enviar(post("/usuarios"), corpo).getStatus() < 300);
    }

    private void assertRecusaNoCampo(String campo, MockHttpServletRequestBuilder pedido, Object corpo) throws Exception {
        MockHttpServletResponse resposta = enviar(pedido, corpo);
        String texto = resposta.getContentAsString();
        assertEquals(422, resposta.getStatus(), campo + ": " + texto);
        JsonNode erros = json.readTree(texto).path("errors");
        boolean temCampo = false;
        for (JsonNode erro : erros) {
            temCampo |= campo.equals(erro.path("field").asText());
        }
        assertTrue(temCampo, campo + ": " + texto);
    }

    private MockHttpServletResponse enviar(MockHttpServletRequestBuilder pedido, Object corpo) throws Exception {
        return mvc.perform(pedido.header("Authorization", "Bearer " + tokens.gerarTokenAdmin(admin, "x", "a", 1))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corpo))).andReturn().getResponse();
    }

    private Map<String, Object> apenadoValido() {
        return new LinkedHashMap<>(Map.of("nome", "Maria", "cpf", "52998224725", "codigo", "2b", "adminId", admin));
    }

    private Map<String, Object> penaValida() {
        return new LinkedHashMap<>(Map.of("usuarioId", usuario, "instituicaoId", instituicao, "tipoPena", "PSC", "dataInicio", "2026-01-05",
                "horasSemanais", 8, "horasTotais", 100, "chaveIdempotencia", UUID.randomUUID().toString()));
    }

    private Long id(String sql, Object... valores) {
        return banco.queryForObject(sql, Long.class, valores);
    }
}
