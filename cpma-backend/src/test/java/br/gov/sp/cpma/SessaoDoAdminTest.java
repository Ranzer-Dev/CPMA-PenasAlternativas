package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.LoginRequest;
import br.gov.sp.cpma.api.dto.TrocarSenhaRequest;
import br.gov.sp.cpma.domain.service.AuthService;
import br.gov.sp.cpma.domain.service.TokenService;
import br.gov.sp.cpma.domain.util.PasswordHasher;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** B16: trocar a senha ou remover o administrador encerra as sessoes que ele ja tinha aberto. */
@SpringBootTest
@AutoConfigureMockMvc
@TesteComBanco
class SessaoDoAdminTest {

    private static final String CPF = "39053344705";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TokenService tokens;
    @Autowired
    private AuthService auth;
    @Autowired
    private JdbcTemplate banco;

    private Long admin;

    @BeforeEach
    void criarAdmin() {
        banco.update("DELETE FROM administrador WHERE cpf = ?", CPF);
        admin = banco.queryForObject("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha, resposta_secreta) "
                + "VALUES (?, now(), 1, 'Delegado', ?, 'azul') RETURNING id_admin", Long.class, CPF, PasswordHasher.hash("senha-antiga-1"));
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM administrador WHERE cpf = ?", CPF);
    }

    private int lista(String token) throws Exception {
        return mvc.perform(get("/usuarios").header("Authorization", "Bearer " + token)).andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("Depois de trocar a senha, o token antigo e recusado e o do novo login vale")
    void trocarSenhaEncerraAsSessoes() throws Exception {
        String antigo = auth.login(new LoginRequest(CPF, "senha-antiga-1")).token();
        assertEquals(200, lista(antigo));

        auth.trocarSenha(new TrocarSenhaRequest(CPF, "senha-antiga-1", "senha-nova-22", null));

        assertEquals(401, lista(antigo));
        assertEquals(200, lista(auth.login(new LoginRequest(CPF, "senha-nova-22")).token()));
    }

    @Test
    @DisplayName("Administrador removido perde o acesso na hora")
    void adminRemovidoPerdeOAcesso() throws Exception {
        String token = auth.login(new LoginRequest(CPF, "senha-antiga-1")).token();
        assertEquals(200, lista(token));

        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);

        assertEquals(401, lista(token));
    }

    @Test
    @DisplayName("Token de antes da V8, sem versao, vale ate a primeira troca de senha")
    void tokenSemVersao() throws Exception {
        SecretKey chave = (SecretKey) ReflectionTestUtils.getField(tokens, "key");
        String semVersao = Jwts.builder().subject(String.valueOf(admin)).claim("type", "ADMIN").claim("nome", "Delegado")
                .expiration(Date.from(Instant.now().plusSeconds(600))).signWith(chave).compact();
        assertEquals(200, lista(semVersao));

        auth.trocarSenha(new TrocarSenhaRequest(CPF, "senha-antiga-1", "senha-nova-22", null));

        assertEquals(401, lista(semVersao));
    }

    @Test
    @DisplayName("B67: token vencido responde 401 TOKEN_EXPIRED, e token adulterado INVALID_TOKEN")
    void tokenVencidoTemCodigoProprio() throws Exception {
        SecretKey chave = (SecretKey) ReflectionTestUtils.getField(tokens, "key");
        String vencido = Jwts.builder().subject(String.valueOf(admin)).claim("type", "ADMIN").claim("nome", "Delegado")
                .expiration(Date.from(Instant.now().minusSeconds(60))).signWith(chave).compact();
        var r = mvc.perform(get("/usuarios").header("Authorization", "Bearer " + vencido)).andReturn().getResponse();
        assertEquals(401, r.getStatus());
        assertEquals("TOKEN_EXPIRED", com.jayway.jsonpath.JsonPath.read(r.getContentAsString(), "$.code"));

        var adulterado = mvc.perform(get("/usuarios").header("Authorization", "Bearer x.y.z")).andReturn().getResponse();
        assertEquals(401, adulterado.getStatus());
        assertEquals("INVALID_TOKEN", com.jayway.jsonpath.JsonPath.read(adulterado.getContentAsString(), "$.code"));
    }
}
