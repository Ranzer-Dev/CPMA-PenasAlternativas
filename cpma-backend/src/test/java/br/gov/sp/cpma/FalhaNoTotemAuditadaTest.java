package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.ValidarBiometriaEtapa2Request;
import br.gov.sp.cpma.api.dto.ValidarCodigoEtapa1Request;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.AuditoriaService;
import br.gov.sp.cpma.domain.service.BiometriaClientService;
import br.gov.sp.cpma.domain.service.BiometriaClientService.BiometriaCompareResult;
import br.gov.sp.cpma.domain.service.TotemService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.when;

/**
 * Com o banco de verdade e sem transacao no teste: a recusa lanca excecao, e o registro dela tem de
 * sobreviver. Com dubles isso passaria mesmo que tudo fosse desfeito.
 * O contexto e descartado porque o limite de codigos errados fica em memoria.
 */
@DirtiesContext
@SpringBootTest
@TesteComBanco
class FalhaNoTotemAuditadaTest {

    private static final String CODIGO = "738251";

    @Autowired
    private TotemService totem;
    @Autowired
    private AuditoriaService auditoria;
    @Autowired
    private JdbcTemplate banco;
    @MockBean
    private BiometriaClientService biometria;

    private Long admin;
    private Long usuario;
    private Long logInicial;
    private Long ultimoLog;

    @BeforeEach
    void criarCodigo() {
        String unico = UUID.randomUUID().toString();
        logInicial = banco.queryForObject("SELECT COALESCE(MAX(id_log), 0) FROM log_acesso_apenado", Long.class);
        ultimoLog = logInicial;
        admin = banco.queryForObject("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin", Long.class, unico);
        usuario = banco.queryForObject("INSERT INTO usuario (cpf, codigo, criado_em, nome, foto, fk_administrador_id_admin) VALUES (?, 'novo', now(), 'Titular', 'foto', ?) RETURNING id_usuario", Long.class, unico, admin);
        banco.update("INSERT INTO codigo_acesso_apenado (codigo, data_expiracao, data_geracao, status, fk_admin_id_admin, fk_usuario_id_usuario) "
                + "VALUES (?, now() + interval '1 hour', now(), 'ATIVO', ?, ?)", CODIGO, admin, usuario);
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM log_acesso_apenado WHERE id_log > ?", logInicial);
        banco.update("DELETE FROM codigo_acesso_apenado WHERE fk_usuario_id_usuario = ?", usuario);
        banco.update("DELETE FROM usuario WHERE id_usuario = ?", usuario);
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    @Test
    @DisplayName("Codigo errado ou vencido fica registrado, e na etapa 2 nao conta como falha de rosto")
    void codigoRecusado() {
        assertEquals("INVALID_OR_EXPIRED_CODE", etapa1("900001"));
        assertRegistro("2FA_ETAPA1_CODIGO", null, "Codigo nao encontrado ou inativo");

        assertEquals("INVALID_OR_EXPIRED_CODE", etapa2("900001"));
        assertRegistro("2FA_ETAPA2_CODIGO", null, "Codigo nao encontrado ou inativo na 2a etapa");

        banco.update("UPDATE codigo_acesso_apenado SET data_expiracao = now() - interval '1 minute' WHERE fk_usuario_id_usuario = ?", usuario);
        assertEquals("INVALID_OR_EXPIRED_CODE", etapa1(CODIGO));
        assertRegistro("2FA_ETAPA1_CODIGO", usuario, "Codigo expirado");
        assertEquals("ALERTA", auditoria.listarLogs(1, null, true).get(0).getNivelRisco());
    }

    @Test
    @DisplayName("Rosto recusado fica registrado como critico; o codigo continua valendo e nao aparece inteiro na auditoria")
    void rostoRecusado() {
        when(biometria.compararFaces(any(), any(), anyDouble())).thenReturn(new BiometriaCompareResult(false, 0.2));

        assertEquals("BIOMETRIA_MISMATCH", etapa2(CODIGO));

        Map<String, Object> log = assertRegistro("2FA_ETAPA2_BIOMETRIA", usuario, "Falha biometrica: rosto nao confere com titular Titular (confianca: 0.2)");
        assertEquals("****51", log.get("codigo_tentado"));
        assertEquals("ATIVO", banco.queryForObject("SELECT status FROM codigo_acesso_apenado WHERE fk_usuario_id_usuario = ?", String.class, usuario));
        assertEquals("CRITICO", auditoria.listarLogs(1, null, true).get(0).getNivelRisco());
        assertEquals(List.of(), auditoria.listarLogs(10, CODIGO, false));
    }

    @Test
    @DisplayName("Servico facial fora do ar fica registrado, sem contar como rosto recusado")
    void servicoFacialForaDoAr() {
        when(biometria.compararFaces(any(), any(), anyDouble()))
                .thenThrow(new DomainException("BIOMETRIC_SERVICE_UNAVAILABLE", "fora", HttpStatus.SERVICE_UNAVAILABLE));

        assertEquals("BIOMETRIC_SERVICE_UNAVAILABLE", etapa2(CODIGO));

        assertRegistro("2FA_ETAPA2_FALHA_TECNICA", usuario, "Servico facial nao respondeu ou respondeu com erro (HTTP 503)");
        assertEquals("ALERTA", auditoria.listarLogs(1, null, true).get(0).getNivelRisco());
    }

    @Test
    @DisplayName("Apenado sem foto cadastrada fica registrado nas duas etapas")
    void semFoto() {
        banco.update("UPDATE usuario SET foto = NULL WHERE id_usuario = ?", usuario);

        assertEquals("USER_PHOTO_NOT_REGISTERED", etapa1(CODIGO));
        assertRegistro("2FA_ETAPA1_CODIGO", usuario, "Apenado sem foto cadastrada");
        assertEquals("USER_PHOTO_NOT_REGISTERED", etapa2(CODIGO));
        assertRegistro("2FA_ETAPA2_CODIGO", usuario, "Apenado sem foto cadastrada");
    }

    private String etapa1(String codigo) {
        return assertThrows(DomainException.class, () -> totem.validarCodigoEtapa1(new ValidarCodigoEtapa1Request(codigo, null))).getCode();
    }

    private String etapa2(String codigo) {
        return assertThrows(DomainException.class, () -> totem.validarBiometriaEtapa2(new ValidarBiometriaEtapa2Request(codigo, "captura", null))).getCode();
    }

    /** Confere que a tentativa gerou exatamente um registro de falha, com o codigo mascarado. */
    private Map<String, Object> assertRegistro(String metodo, Long titular, String mensagem) {
        List<Map<String, Object>> novos = banco.queryForList("SELECT * FROM log_acesso_apenado WHERE id_log > ? ORDER BY id_log", ultimoLog);
        assertEquals(1, novos.size(), "registros gravados por esta tentativa");
        Map<String, Object> log = novos.get(0);
        assertEquals(metodo, log.get("metodo"));
        assertEquals(0, log.get("sucesso"));
        assertEquals(mensagem, log.get("mensagem"));
        assertEquals(titular, log.get("fk_usuario_id_usuario"));
        assertFalse(log.get("codigo_tentado").toString().matches("\\d{6}"), "codigo inteiro no registro");
        ultimoLog = (Long) log.get("id_log");
        return log;
    }
}
