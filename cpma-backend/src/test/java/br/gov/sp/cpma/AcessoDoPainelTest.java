package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.service.TokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Ninguem entra com credencial fixa no codigo, nem de outra maquina. */
@SpringBootTest
@AutoConfigureMockMvc
@TesteComBanco
class AcessoDoPainelTest {

    private static final String CPF = "39053344705";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate banco;
    @Autowired
    private TokenService tokens;
    @Autowired
    private Environment ambiente;

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM administrador WHERE cpf = ?", CPF);
    }

    private static MockHttpServletRequestBuilder enviar(String rota, String corpo) {
        return post(rota).contentType(MediaType.APPLICATION_JSON).content(corpo);
    }

    @Test
    @DisplayName("O servidor so escuta na propria maquina e nao cria administrador ao subir")
    void padraoFechado() {
        assertEquals("127.0.0.1", ambiente.getProperty("server.address"));
        assertEquals(0, banco.queryForObject("SELECT count(*) FROM administrador WHERE lower(trim(resposta_secreta)) = 'branco'", Integer.class));
    }

    @Test
    @DisplayName("De outra maquina, login, senha e token de administrador sao recusados")
    void outraMaquina() throws Exception {
        for (String rota : new String[]{"/auth/login", "/auth/redefinir-senha", "/auth/primeiro-acesso", "/auth/trocar-senha"}) {
            mvc.perform(enviar(rota, "{}").with(r -> { r.setRemoteAddr("192.168.0.50"); return r; }))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PAINEL_FORA_DA_REDE"));
        }
        // o administrador do token precisa existir: removido, o acesso cai (B16)
        Long admin = banco.queryForObject("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) "
                + "VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin", Long.class, CPF);
        String token = "Bearer " + tokens.gerarTokenAdmin(admin, CPF, "a", 1);
        mvc.perform(get("/usuarios").header("Authorization", token).header("X-Forwarded-For", "127.0.0.1")
                        .with(r -> { r.setRemoteAddr("192.168.0.50"); return r; }))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PAINEL_FORA_DA_REDE"));
        mvc.perform(get("/usuarios").header("Authorization", token)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("A conta antiga perde a resposta publica na migracao e so entra depois de trocar a senha")
    void contaAntiga() throws Exception {
        banco.update("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha, pergunta_secreta, resposta_secreta) "
                + "VALUES (?, now(), 1, 'Antiga', ?, 'p', 'Branco')", CPF, br.gov.sp.cpma.domain.util.PasswordHasher.hash("admin123"));
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V5__anula_resposta_secreta_publica.sql")).execute(banco.getDataSource());

        mvc.perform(enviar("/auth/redefinir-senha", "{\"cpf\":\"" + CPF + "\",\"respostaSecreta\":\"Branco\",\"novaSenha\":\"invasor1\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(enviar("/auth/login", "{\"cpf\":\"" + CPF + "\",\"senha\":\"admin123\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SENHA_PADRAO"));
        mvc.perform(enviar("/auth/trocar-senha", "{\"cpf\":\"" + CPF + "\",\"senhaAtual\":\"admin123\",\"novaSenha\":\"minha-senha\",\"respostaSecreta\":\"gato\"}"))
                .andExpect(status().isOk());
        mvc.perform(enviar("/auth/login", "{\"cpf\":\"" + CPF + "\",\"senha\":\"minha-senha\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());
        mvc.perform(get("/auth/primeiro-acesso")).andExpect(status().isOk()).andExpect(jsonPath("$.pendente").value(false));
    }
}
