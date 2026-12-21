package br.gov.sp.cpma;

import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import br.gov.sp.cpma.domain.entity.MetodoAcesso;
import br.gov.sp.cpma.api.dto.EstatisticasAuditoriaDTO;
import br.gov.sp.cpma.api.dto.LogAuditoriaDTO;
import br.gov.sp.cpma.domain.entity.LogAcessoApenado;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import br.gov.sp.cpma.domain.service.AuditoriaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuditoriaServiceTest {

    @Mock
    private LogAcessoApenadoRepository logAcessoRepository;

    @Mock
    private br.gov.sp.cpma.domain.repository.EventoAdministrativoRepository eventoRepository;

    @InjectMocks
    private AuditoriaService auditoriaService;

    private Usuario usuario;
    private LogAcessoApenado logSucesso;
    private LogAcessoApenado logFalhaBiometrica;
    private LogAcessoApenado logFalhaCodigo;

    @BeforeEach
    void setUp() {
        usuario = new Usuario();
        usuario.setIdUsuario(10L);
        usuario.setNome("Joao Silva");
        usuario.setCpf("12345678901");
        usuario.setCodigo("PEN-100");

        logSucesso = new LogAcessoApenado();
        logSucesso.setIdLog(1L);
        logSucesso.setUsuario(usuario);
        logSucesso.setMetodo(MetodoAcesso.ETAPA2_BIOMETRIA);
        logSucesso.setSucesso(true);
        logSucesso.setCodigoTentado("123456");
        logSucesso.setMensagem("Acesso 2FA validado com sucesso");
        logSucesso.setDataHora(Instant.now().minus(Duration.ofMinutes(10)));

        logFalhaBiometrica = new LogAcessoApenado();
        logFalhaBiometrica.setIdLog(2L);
        logFalhaBiometrica.setUsuario(usuario);
        logFalhaBiometrica.setMetodo(MetodoAcesso.ETAPA2_BIOMETRIA);
        logFalhaBiometrica.setSucesso(false);
        logFalhaBiometrica.setCodigoTentado("123456");
        logFalhaBiometrica.setMensagem("Falha biometrica: rosto nao confere com titular");
        logFalhaBiometrica.setDataHora(Instant.now().minus(Duration.ofMinutes(5)));

        logFalhaCodigo = new LogAcessoApenado();
        logFalhaCodigo.setIdLog(3L);
        logFalhaCodigo.setMetodo(MetodoAcesso.CODIGO_ACESSO);
        logFalhaCodigo.setSucesso(false);
        logFalhaCodigo.setCodigoTentado("999999");
        logFalhaCodigo.setMensagem("Codigo nao encontrado ou inativo");
        logFalhaCodigo.setDataHora(Instant.now().minus(Duration.ofMinutes(1)));
    }

    @Test
    @DisplayName("Deve listar todos os logs e classificar riscos corretamente")
    void deveListarTodosOsLogsComClassificacaoDeRisco() {
        when(logAcessoRepository.findAllByOrderByDataHoraDesc())
                .thenReturn(List.of(logFalhaCodigo, logFalhaBiometrica, logSucesso));

        List<LogAuditoriaDTO> dtos = auditoriaService.listarLogs(10, null, false);

        assertEquals(3, dtos.size());
        assertEquals("ALERTA", dtos.get(0).getNivelRisco());
        assertEquals("CRITICO", dtos.get(1).getNivelRisco());
        assertEquals("NORMAL", dtos.get(2).getNivelRisco());
        assertTrue(dtos.get(2).isSucesso());
        assertFalse(dtos.get(1).isSucesso());
    }

    @Test
    @DisplayName("Deve filtrar logs por termo de busca")
    void deveFiltrarLogsPorTermo() {
        when(logAcessoRepository.findAllByOrderByDataHoraDesc())
                .thenReturn(List.of(logFalhaCodigo, logFalhaBiometrica, logSucesso));

        List<LogAuditoriaDTO> dtos = auditoriaService.listarLogs(10, "Joao", false);

        assertEquals(2, dtos.size());
        assertEquals("Joao Silva", dtos.get(0).getUsuarioNome());
    }

    @Test
    @DisplayName("Deve calcular estatisticas de auditoria corretamente")
    void deveCalcularEstatisticasDeAuditoria() {
        when(logAcessoRepository.findAll())
                .thenReturn(List.of(logFalhaCodigo, logFalhaBiometrica, logSucesso));

        EstatisticasAuditoriaDTO stats = auditoriaService.obterEstatisticas();

        assertEquals(3, stats.totalLogs());
        assertEquals(1, stats.totalSucessos());
        assertEquals(2, stats.totalFalhas());
        assertEquals(1, stats.falhasBiometricas());
        assertEquals(1, stats.falhasCodigo());
    }

    @ParameterizedTest(name = "falha com {0} -> {1}")
    @CsvSource({
            "ETAPA2_BIOMETRIA,        CRITICO",
            "RECONHECIMENTO_FACIAL,   CRITICO",
            "FACIAL,                  CRITICO",
            "ETAPA1_CODIGO,           ALERTA",
            "CODIGO_ACESSO,           ALERTA",
            "TERMINAL_NAO_AUTORIZADO, ALERTA"
    })
    void todaFalhaBiometricaECritica(MetodoAcesso metodo, String risco) {
        LogAcessoApenado falha = new LogAcessoApenado();
        falha.setMetodo(metodo);
        falha.setSucesso(false);
        falha.setMensagem("Tentativa recusada");
        when(logAcessoRepository.findAllByOrderByDataHoraDesc()).thenReturn(List.of(falha));

        List<LogAuditoriaDTO> dtos = auditoriaService.listarLogs(null, null, false);

        assertEquals(risco, dtos.get(0).getNivelRisco());
    }

    @ParameterizedTest(name = "falha por codigo com mensagem \"{0}\" -> {1}")
    @CsvSource(delimiter = ';', nullValues = "NULO", value = {
            "Rosto nao confere;          CRITICO",
            "Falha BIOMETRICA no totem;  CRITICO",
            "Codigo expirado;            ALERTA",
            "NULO;                       ALERTA"
    })
    void mensagemQueCitaORostoTambemECritica(String mensagem, String risco) {
        LogAcessoApenado falha = new LogAcessoApenado();
        falha.setMetodo(MetodoAcesso.ETAPA1_CODIGO);
        falha.setSucesso(false);
        falha.setMensagem(mensagem);
        when(logAcessoRepository.findAllByOrderByDataHoraDesc()).thenReturn(List.of(falha));

        assertEquals(risco, auditoriaService.listarLogs(null, null, false).get(0).getNivelRisco());
    }

    @Test
    void falhaSemMetodoNemMensagemEAlerta() {
        LogAcessoApenado falha = new LogAcessoApenado();
        falha.setSucesso(false);
        when(logAcessoRepository.findAllByOrderByDataHoraDesc()).thenReturn(List.of(falha));

        assertEquals("ALERTA", auditoriaService.listarLogs(null, null, false).get(0).getNivelRisco());
    }

    @ParameterizedTest(name = "termo \"{0}\" encontra os logs {1}")
    @CsvSource(delimiter = ';', value = {
            "'  JOAO ';       1,2",
            "345678;          1,2",
            "999999;          3",
            "INATIVO;         3",
            "codigo_acesso;   3",
            "2fa_etapa2;      1,2",
            "PEN-100;         ''",
            "'';              1,2,3"
    })
    void buscaPorTermoOlhaNomeCpfCodigoMensagemEMetodo(String termo, String idsEsperados) {
        when(logAcessoRepository.findAllByOrderByDataHoraDesc())
                .thenReturn(List.of(logSucesso, logFalhaBiometrica, logFalhaCodigo));

        String ids = auditoriaService.listarLogs(null, termo, false).stream()
                .map(dto -> String.valueOf(dto.getIdLog()))
                .collect(java.util.stream.Collectors.joining(","));

        assertEquals(idsEsperados == null ? "" : idsEsperados, ids);
    }

    @ParameterizedTest(name = "limite {0} devolve {1} logs")
    @CsvSource({"2, 2", "0, 3", ", 3"})
    void limiteSoValeQuandoPositivo(Integer limite, int quantidade) {
        when(logAcessoRepository.findAllByOrderByDataHoraDesc())
                .thenReturn(List.of(logSucesso, logFalhaBiometrica, logFalhaCodigo));

        assertEquals(quantidade, auditoriaService.listarLogs(limite, null, null).size());
    }

    @Test
    @DisplayName("Somente falhas busca direto as falhas no repositorio")
    void somenteFalhasConsultaOsMalsucedidos() {
        when(logAcessoRepository.findBySucessoOrderByDataHoraDesc(false)).thenReturn(List.of(logFalhaCodigo));

        List<LogAuditoriaDTO> dtos = auditoriaService.listarLogs(null, null, true);

        assertEquals(List.of(3L), dtos.stream().map(LogAuditoriaDTO::getIdLog).toList());
    }

    @ParameterizedTest(name = "limite {0} busca {1}")
    @CsvSource({", 150", "0, 150", "-5, 150", "1, 1", "500, 500", "900, 500"})
    @DisplayName("Eventos: sem limite valido busca 150, e nunca mais de 500")
    void limiteDosEventos(Integer limite, int esperado) {
        when(eventoRepository.findAllByOrderByDataHoraDescIdEventoDesc(any())).thenReturn(List.of());

        auditoriaService.listarEventos(limite);

        verify(eventoRepository).findAllByOrderByDataHoraDescIdEventoDesc(
                org.springframework.data.domain.PageRequest.of(0, esperado));
    }
}
