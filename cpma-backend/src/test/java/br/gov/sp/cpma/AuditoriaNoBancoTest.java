package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.EstatisticasAuditoriaDTO;
import br.gov.sp.cpma.api.dto.LogAuditoriaDTO;
import br.gov.sp.cpma.domain.service.AuditoriaService;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * B68: a auditoria filtra, limita e conta no banco, em vez de carregar todos os registros de acesso.
 * Os registros daqui sao reconhecidos pelo id (maior que o ultimo de antes do teste).
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@TesteComBanco
class AuditoriaNoBancoTest {

    @Autowired
    private AuditoriaService auditoria;
    @Autowired
    private JdbcTemplate banco;
    @Autowired
    private EntityManagerFactory fabrica;

    private Long logInicial;
    private Long admin;
    private final List<Long> meus = new ArrayList<>();

    @BeforeEach
    void preparar() {
        logInicial = banco.queryForObject("SELECT COALESCE(MAX(id_log), 0) FROM log_acesso_apenado", Long.class);
        String unico = UUID.randomUUID().toString();
        admin = banco.queryForObject("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin", Long.class, unico);
        Long joao = banco.queryForObject("INSERT INTO usuario (cpf, codigo, criado_em, nome, fk_administrador_id_admin) VALUES ('12345678901x', 'PEN-100', now(), 'Joao Xyzwq', ?) RETURNING id_usuario", Long.class, admin);
        // 1: sucesso do Joao; 2: falha biometrica do Joao; 3: falha de codigo sem apenado, com % e _ na mensagem
        meus.add(log(joao, "2FA_ETAPA2_BIOMETRIA", 1, "123456", "Acesso 2FA validado com sucesso", 30));
        meus.add(log(joao, "2FA_ETAPA2_BIOMETRIA", 0, "123456", "Falha: nao confere com titular", 20));
        meus.add(log(null, "CODIGO_ACESSO", 0, "999999", "Codigo nao encontrado ou INATIVO 100%_x", 10));
    }

    private Long log(Long usuario, String metodo, int sucesso, String codigo, String mensagem, int minutosAtras) {
        return banco.queryForObject("INSERT INTO log_acesso_apenado (fk_usuario_id_usuario, metodo, sucesso, codigo_tentado, mensagem, data_hora) "
                + "VALUES (?, ?, ?, ?, ?, now() - make_interval(mins => ?)) RETURNING id_log", Long.class, usuario, metodo, sucesso, codigo, mensagem, minutosAtras);
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM log_acesso_apenado WHERE id_log > ?", logInicial);
        banco.update("DELETE FROM usuario WHERE fk_administrador_id_admin = ?", admin);
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    /** Posicoes (1, 2, 3) dos registros deste teste que a busca devolveu, na ordem devolvida. */
    private String meusEncontrados(String termo, Boolean apenasFalhas) {
        return auditoria.listarLogs(500, termo, apenasFalhas).stream()
                .map(LogAuditoriaDTO::getIdLog)
                .filter(meus::contains)
                .map(id -> String.valueOf(meus.indexOf(id) + 1))
                .collect(Collectors.joining(","));
    }

    @ParameterizedTest(name = "termo \"{0}\" encontra {1}")
    @CsvSource(delimiter = ';', value = {
            "'  XYZWQ ';      2,1",
            "345678901x;      2,1",
            "999999;          3",
            "inativo;         3",
            "codigo_acesso;   3",
            "2fa_etapa2_bio;  2,1",
            "'100%_x';        3",
            "'0%x';           ''",
            "'nao_encontrado'; ''",
            "PEN-100;         ''"
    })
    void buscaPorTermo(String termo, String esperados) {
        assertEquals(esperados == null ? "" : esperados, meusEncontrados(termo, false));
    }

    @Test
    @DisplayName("Sem termo, vem tudo do mais novo ao mais antigo; somente falhas tira o sucesso")
    void ordemEFalhas() {
        assertEquals("3,2,1", meusEncontrados(null, null));
        assertEquals("3,2", meusEncontrados("", true));
    }

    @Test
    @DisplayName("O limite e aplicado no banco: com 30 registros que batem, carrega so os 5 pedidos")
    void limiteNoBanco() {
        for (int i = 0; i < 30; i++) {
            log(null, "CODIGO_ACESSO", 0, "777777", "lote-b68", 40 + i);
        }
        Statistics stats = fabrica.unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        List<LogAuditoriaDTO> logs = auditoria.listarLogs(5, "lote-b68", false);

        assertEquals(5, logs.size());
        assertTrue(stats.getEntityStatistics("br.gov.sp.cpma.domain.entity.LogAcessoApenado").getLoadCount() <= 5,
                "registros carregados: " + stats.getEntityStatistics("br.gov.sp.cpma.domain.entity.LogAcessoApenado").getLoadCount());
    }

    @Test
    @DisplayName("Estatisticas contam no banco, sem carregar registros, e classificam como antes")
    void estatisticasNoBanco() {
        banco.update("DELETE FROM log_acesso_apenado WHERE id_log > ?", logInicial);
        EstatisticasAuditoriaDTO antes = auditoria.obterEstatisticas();
        log(null, "2FA_ETAPA2_BIOMETRIA", 1, null, "ok", 1);
        log(null, "RECONHECIMENTO_FACIAL", 0, null, "nao reconhecido", 1);
        log(null, "2FA_ETAPA1_CODIGO", 0, null, "Rosto fora do quadro", 1);
        log(null, "2FA_ETAPA1_CODIGO", 0, null, "Falha BIOMETRICA", 1);
        log(null, "2FA_ETAPA1_CODIGO", 0, null, "Codigo expirado", 1);
        log(null, "2FA_ETAPA1_CODIGO", 0, null, null, 1);
        Statistics stats = fabrica.unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        EstatisticasAuditoriaDTO depois = auditoria.obterEstatisticas();

        assertEquals(0, stats.getEntityStatistics("br.gov.sp.cpma.domain.entity.LogAcessoApenado").getLoadCount());
        assertEquals(6, depois.totalLogs() - antes.totalLogs());
        assertEquals(1, depois.totalSucessos() - antes.totalSucessos());
        assertEquals(5, depois.totalFalhas() - antes.totalFalhas());
        assertEquals(3, depois.falhasBiometricas() - antes.falhasBiometricas());
        assertEquals(2, depois.falhasCodigo() - antes.falhasCodigo());
    }
}
