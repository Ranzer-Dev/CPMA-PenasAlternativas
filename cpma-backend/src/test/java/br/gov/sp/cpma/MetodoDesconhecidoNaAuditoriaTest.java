package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.LogAuditoriaDTO;
import br.gov.sp.cpma.domain.service.AuditoriaService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** B63: um registro com metodo que o sistema nao conhece nao pode derrubar a tela de auditoria. */
@SpringBootTest
@TesteComBanco
class MetodoDesconhecidoNaAuditoriaTest {

    @Autowired
    private AuditoriaService auditoria;
    @Autowired
    private JdbcTemplate banco;

    private Long logInicial;

    @BeforeEach
    void gravarMetodoDesconhecido() {
        logInicial = banco.queryForObject("SELECT COALESCE(MAX(id_log), 0) FROM log_acesso_apenado", Long.class);
        banco.update("INSERT INTO log_acesso_apenado (data_hora, mensagem, metodo, sucesso) VALUES (now(), 'metodo-orfao-B63', 'METODO_DO_FUTURO', 0)");
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM log_acesso_apenado WHERE id_log > ?", logInicial);
    }

    @Test
    @DisplayName("A listagem e as estatisticas abrem, e o registro aparece com o metodo DESCONHECIDO")
    void listagemAbreComMetodoDesconhecido() {
        List<LogAuditoriaDTO> logs = assertDoesNotThrow(() -> auditoria.listarLogs(50, "metodo-orfao-B63", null));
        assertEquals(1, logs.size());
        assertEquals("DESCONHECIDO", logs.get(0).getMetodo());
        assertDoesNotThrow(() -> auditoria.obterEstatisticas());
    }
}
