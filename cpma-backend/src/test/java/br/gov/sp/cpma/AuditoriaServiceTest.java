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
import org.springframework.data.domain.PageRequest;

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
        when(logAcessoRepository.buscar(any(), any(), any(), any()))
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
    @DisplayName("O termo vai ao banco em minusculas, sem espacos e escapado, com os metodos cujo codigo o contem")
    void termoVaiAoBancoEscapado() {
        auditoriaService.listarLogs(10, "  2FA_ETAPA2_B% ", false);

        verify(logAcessoRepository).buscar(isNull(), eq("%2fa!_etapa2!_b!%%"), eq(List.of()), any());

        auditoriaService.listarLogs(10, " Etapa2_Bio", false);

        verify(logAcessoRepository).buscar(isNull(), eq("%etapa2!_bio%"), eq(List.of(MetodoAcesso.ETAPA2_BIOMETRIA)), any());
    }

    @Test
    @DisplayName("Sem termo o padrao vai vazio, o que nao filtra")
    void semTermoNaoFiltra() {
        auditoriaService.listarLogs(10, "   ", null);

        verify(logAcessoRepository).buscar(isNull(), eq(""), any(), any());
    }

    @Test
    @DisplayName("Estatisticas: falhas sao o total menos os sucessos, e as de codigo, as falhas que nao sao biometricas")
    void deveCalcularEstatisticasDeAuditoria() {
        when(logAcessoRepository.count()).thenReturn(10L);
        when(logAcessoRepository.countBySucesso(true)).thenReturn(4L);
        when(logAcessoRepository.contarFalhasBiometricas(false,
                List.of(MetodoAcesso.ETAPA2_BIOMETRIA, MetodoAcesso.RECONHECIMENTO_FACIAL, MetodoAcesso.FACIAL))).thenReturn(1L);

        EstatisticasAuditoriaDTO stats = auditoriaService.obterEstatisticas();

        assertEquals(new EstatisticasAuditoriaDTO(10, 4, 6, 1, 5), stats);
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
        when(logAcessoRepository.buscar(any(), any(), any(), any())).thenReturn(List.of(falha));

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
        when(logAcessoRepository.buscar(any(), any(), any(), any())).thenReturn(List.of(falha));

        assertEquals(risco, auditoriaService.listarLogs(null, null, false).get(0).getNivelRisco());
    }

    @Test
    void falhaSemMetodoNemMensagemEAlerta() {
        LogAcessoApenado falha = new LogAcessoApenado();
        falha.setSucesso(false);
        when(logAcessoRepository.buscar(any(), any(), any(), any())).thenReturn(List.of(falha));

        assertEquals("ALERTA", auditoriaService.listarLogs(null, null, false).get(0).getNivelRisco());
    }

    @ParameterizedTest(name = "limite {0} pede {1} ao banco")
    @CsvSource({"2, 2", "1, 1", "0, 150", "-3, 150", ", 150"})
    void limiteSoValeQuandoPositivo(Integer limite, int pedidos) {
        auditoriaService.listarLogs(limite, null, null);

        verify(logAcessoRepository).buscar(isNull(), eq(""), any(), eq(PageRequest.of(0, pedidos)));
    }

    @Test
    @DisplayName("Somente falhas pede ao banco so os malsucedidos")
    void somenteFalhasConsultaOsMalsucedidos() {
        auditoriaService.listarLogs(null, null, true);

        verify(logAcessoRepository).buscar(eq(false), eq(""), any(), any());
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
