package br.gov.sp.cpma;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * O filtro e o servidor precisam ler o mesmo caminho. Usa o Tomcat de verdade e socket cru: o MockMvc e os
 * clientes HTTP normalizam o endereco antes de enviar e escondem a diferenca.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TesteComBanco
@TotemDeTeste
class TotemSecurityFilterTomcatTest {

    private static final String CODIGO = "T0MCAT";

    @LocalServerPort
    private int porta;
    @Value("${cpma.totem.terminal-key}")
    private String chave;
    @Autowired
    private JdbcTemplate banco;

    private Long admin;
    private Long usuario;

    @BeforeEach
    void criarCodigo() {
        String unico = UUID.randomUUID().toString();
        admin = banco.queryForObject("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin", Long.class, unico);
        usuario = banco.queryForObject("INSERT INTO usuario (cpf, codigo, criado_em, nome, foto, fk_administrador_id_admin) VALUES (?, ?, now(), 'Apenado Protegido', 'f', ?) RETURNING id_usuario", Long.class, unico, unico, admin);
        banco.update("INSERT INTO codigo_acesso_apenado (codigo, data_expiracao, data_geracao, status, fk_admin_id_admin, fk_usuario_id_usuario) VALUES (?, now() + interval '1 hour', now(), 'ATIVO', ?, ?)", CODIGO, admin, usuario);
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM log_acesso_apenado WHERE metodo = 'TERMINAL_NAO_AUTORIZADO'");
        banco.update("DELETE FROM codigo_acesso_apenado WHERE fk_usuario_id_usuario = ?", usuario);
        banco.update("DELETE FROM usuario WHERE id_usuario = ?", usuario);
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/v1/totem/etapa1/validar-codigo",
            "/api/v1/%74otem/etapa1/validar-codigo",
            "/api/v1/totem/%65tapa1/validar-codigo",
            "/api/v1;x=1/totem/etapa1/validar-codigo",
            "/api/v1/totem;x=1/etapa1/validar-codigo",
            "/api/v1/totem/etapa1;x=1/validar-codigo",
            "//api/v1/totem/etapa1/validar-codigo",
            "/api/v1//totem/etapa1/validar-codigo",
            "/api/v1/./totem/etapa1/validar-codigo",
            "/api/v1/x/../totem/etapa1/validar-codigo"
    })
    @DisplayName("Sem a chave do terminal, nenhuma escrita do endereco passa pelo filtro")
    void semChave(String caminho) throws Exception {
        String etapa1 = enviar(caminho, null);
        assertTrue(etapa1.startsWith("HTTP/1.1 403"), etapa1);
        assertFalse(etapa1.contains("Apenado Protegido"), etapa1);

        String etapa2 = enviar(caminho.replace("validar-codigo", "validar-biometria").replace("tapa1", "tapa2"), null);
        assertTrue(etapa2.startsWith("HTTP/1.1 403"), etapa2);
    }

    @Test
    @DisplayName("Com a chave, a rota normal responde")
    void comChave() throws Exception {
        String resposta = enviar("/api/v1/totem/etapa1/validar-codigo", chave);
        assertTrue(resposta.startsWith("HTTP/1.1 200"), resposta);
        assertTrue(resposta.contains("Apenado Protegido"), resposta);
    }

    private String enviar(String caminho, String chaveDoTerminal) throws Exception {
        String corpo = "{\"codigo\":\"" + CODIGO + "\",\"fotoCapturadaBase64\":\"x\"}";
        try (Socket s = new Socket("127.0.0.1", porta)) {
            s.setSoTimeout(30000);
            s.getOutputStream().write(("POST " + caminho + " HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\nContent-Type: application/json\r\n"
                    + (chaveDoTerminal == null ? "" : "X-Totem-Terminal-Key: " + chaveDoTerminal + "\r\n")
                    + "Content-Length: " + corpo.length() + "\r\n\r\n" + corpo).getBytes(StandardCharsets.UTF_8));
            return new String(s.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
