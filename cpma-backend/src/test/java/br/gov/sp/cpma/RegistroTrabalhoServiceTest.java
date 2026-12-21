package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroRegistroTrabalhoRequest;
import br.gov.sp.cpma.api.dto.RegistroTrabalhoResponse;
import br.gov.sp.cpma.api.dto.ResumoCumprimentoResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.entity.AcaoAdministrativa;
import br.gov.sp.cpma.domain.entity.EventoAdministrativo;
import br.gov.sp.cpma.domain.entity.Instituicao;
import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.RegistroDeTrabalho;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.EventoAdministrativoRepository;
import br.gov.sp.cpma.domain.repository.InstituicaoRepository;
import br.gov.sp.cpma.domain.repository.PenaRepository;
import br.gov.sp.cpma.domain.repository.RegistroDeTrabalhoRepository;
import br.gov.sp.cpma.domain.repository.UsuarioRepository;
import br.gov.sp.cpma.domain.service.RegistroTrabalhoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class RegistroTrabalhoServiceTest {

    @Mock
    private RegistroDeTrabalhoRepository registroRepository;
    @Mock
    private PenaRepository penaRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private InstituicaoRepository instituicaoRepository;
    @Mock
    private EventoAdministrativoRepository eventoRepository;

    // 10/03/2026 as 22h em Sao Paulo: em UTC ja e dia 11.
    @Spy
    private Clock relogio = Clock.fixed(Instant.parse("2026-03-11T01:00:00Z"), ZoneId.of("America/Sao_Paulo"));

    @InjectMocks
    private RegistroTrabalhoService registroService;

    private Pena pena;
    private Instituicao principal;

    @BeforeEach
    void setUp() {
        principal = instituicao(1L);
        pena = new Pena();
        pena.setIdPena(50L);
        pena.setDataInicio(LocalDate.of(2026, 3, 2));
        pena.setHorasTotais(200);
        pena.setInstituicaoPrincipal(principal);
        pena.setInstituicoesVinculadas(List.of(instituicao(2L)));
        Usuario usuario = new Usuario();
        usuario.setIdUsuario(7L);
        pena.setUsuario(usuario);
        lenient().when(penaRepository.findById(50L)).thenReturn(Optional.of(pena));
        lenient().when(registroRepository.save(any(RegistroDeTrabalho.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @ParameterizedTest(name = "{0}/{1}/{2}/{3} -> {4} min")
    @CsvSource({
            "08:00,    12:00,    13:00, 17:00, 480",
            "08:00,    12:20,    13:00, 17:00, 500",
            "08:00:00, 12:00:00, ,      ,      240",
            "' 08:00', '',       '',    17:00, 540",
            "08:00,    12:00,    12:00, 17:00, 540"
    })
    @DisplayName("Minutos saem dos horarios, sem arredondar")
    void minutosSaemDosHorarios(String inicio, String almoco, String volta, String saida, int esperado) {
        assertEquals(esperado, registroService.registrar(pedido(inicio, almoco, volta, saida)).getMinutosCumpridos());
    }

    @ParameterizedTest(name = "{0}/{1}/{2}/{3} -> {4}")
    @CsvSource({
            "17:00, ,      ,      08:00, HORARIOS_FORA_DE_ORDEM",
            "08:00, ,      ,      08:00, HORARIOS_FORA_DE_ORDEM",
            "08:00, 07:00, 13:00, 17:00, HORARIOS_FORA_DE_ORDEM",
            "08:00, 13:00, 12:00, 17:00, HORARIOS_FORA_DE_ORDEM",
            "13:00, 12:00, 12:00, 17:00, HORARIOS_FORA_DE_ORDEM",
            "08:00, 12:00, 12:00, 12:00, HORARIOS_FORA_DE_ORDEM",
            "12:00, 12:00, 12:00, 17:00, HORARIOS_FORA_DE_ORDEM",
            "08:00, 12:00, 13:00, 12:30, HORARIOS_FORA_DE_ORDEM",
            "22:00, ,      ,      02:00, HORARIOS_FORA_DE_ORDEM",
            "08:00, 12:00, ,      17:00, ALMOCO_INCOMPLETO",
            "08:00, ,      13:00, 17:00, ALMOCO_INCOMPLETO",
            "08:00, ,      ,      ,      JORNADA_SEM_HORAS",
            ",      ,      ,      ,      JORNADA_SEM_HORAS"
    })
    void recusaHorariosIncoerentes(String inicio, String almoco, String volta, String saida, String codigo) {
        assertRecusa(codigo, pedido(inicio, almoco, volta, saida));
    }

    @ParameterizedTest(name = "dia {0} -> {1}")
    @CsvSource({
            "2026-03-01, DATA_ANTERIOR_A_PENA",
            "2026-03-11, DATA_FUTURA"
    })
    @DisplayName("Dia futuro (no fuso de Sao Paulo) ou anterior a pena e recusado")
    void recusaDataForaDoPeriodo(LocalDate data, String codigo) {
        CadastroRegistroTrabalhoRequest req = manha();
        req.setDataTrabalho(data);

        assertRecusa(codigo, req);
    }

    @ParameterizedTest
    @CsvSource({"2026-03-02", "2026-03-10"})
    @DisplayName("O primeiro dia da pena e o dia de hoje sao aceitos")
    void aceitaOsLimitesDoPeriodo(LocalDate data) {
        CadastroRegistroTrabalhoRequest req = manha();
        req.setDataTrabalho(data);

        assertEquals(data, registroService.registrar(req).getDataTrabalho());
    }

    @Test
    @DisplayName("No mesmo dia, so e aceito outro registro que nao coincida com o primeiro")
    void recusaJornadaSobreposta() {
        RegistroDeTrabalho existente = registro();
        existente.setHorarioInicio(LocalTime.of(8, 0));
        existente.setHorarioSaida(LocalTime.of(12, 0));
        when(registroRepository.findByPena_Usuario_IdUsuarioAndDataTrabalho(7L, LocalDate.of(2026, 3, 2))).thenReturn(List.of(existente));

        assertRecusa("JORNADA_SOBREPOSTA", pedido("11:59", null, null, "15:00"));
        assertEquals(180, registroService.registrar(pedido("12:00", null, null, "15:00")).getMinutosCumpridos());
    }

    @Test
    @DisplayName("12 dias de 8h20 concluem uma pena de 100h (em horas decimais faltava 0,04h)")
    void resumoSomaMinutosExatos() {
        pena.setHorasTotais(100);
        when(registroRepository.somarMinutosCumpridosPorPena(50L)).thenReturn(12 * 500L);

        ResumoCumprimentoResponse resumo = registroService.obterResumo(50L);

        assertEquals("CONCLUIDA", resumo.getStatus());
        assertEquals(0, resumo.getMinutosRestantes());
        assertEquals(100.0, resumo.getPercentualConcluido());
    }

    @Test
    @DisplayName("Faltando um minuto a pena continua em cumprimento")
    void resumoComUmMinutoFaltando() {
        pena.setHorasTotais(100);
        when(registroRepository.somarMinutosCumpridosPorPena(50L)).thenReturn(5999L);

        assertEquals("EM_CUMPRIMENTO", registroService.obterResumo(50L).getStatus());
        assertEquals(1, registroService.obterResumo(50L).getMinutosRestantes());
    }

    @Test
    @DisplayName("Pena cumprida nao recebe mais jornada, e a recusa diz o total (B55)")
    void recusaDepoisDeCumprida() {
        when(registroRepository.somarMinutosCumpridosPorPena(50L)).thenReturn(200 * 60L);

        DomainException ex = assertThrows(DomainException.class, () -> registroService.registrar(manha()));

        assertEquals("PENA_CONCLUIDA", ex.getCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertTrue(ex.getMessage().contains("02/03/2026") && ex.getMessage().contains("200h"), ex.getMessage());
        verify(registroRepository, never()).save(any());
    }

    @Test
    @DisplayName("Faltando um minuto, a jornada que completa a pena entra inteira, mesmo passando do total")
    void aceitaAQueCompletaAPena() {
        when(registroRepository.somarMinutosCumpridosPorPena(50L)).thenReturn(200 * 60L - 1);

        assertEquals(480, registroService.registrar(pedido("08:00", "12:00", "13:00", "17:00")).getMinutosCumpridos());
    }

    private void assertRecusa(String codigo, CadastroRegistroTrabalhoRequest req) {
        assertEquals(codigo, assertThrows(DomainException.class, () -> registroService.registrar(req)).getCode());
        verify(registroRepository, never()).save(any());
    }

    @Test
    @DisplayName("Instituicao informada e vinculada a pena e a do registro")
    void instituicaoInformada() {
        CadastroRegistroTrabalhoRequest req = manha();
        req.setInstituicaoId(2L);

        assertEquals(2L, registroService.registrar(req).getInstituicaoId());
    }

    @Test
    @DisplayName("Sem instituicao no pedido vale a principal; inexistente ou de fora da pena e recusada")
    void instituicaoAusenteOuDeFora() {
        CadastroRegistroTrabalhoRequest outra = manha();
        outra.setInstituicaoId(9L);

        assertRecusa("INSTITUICAO_NOT_FOUND", outra);
        when(instituicaoRepository.existsById(9L)).thenReturn(true);
        assertRecusa("INSTITUICAO_FORA_DA_PENA", outra);
        assertEquals(1L, registroService.registrar(manha()).getInstituicaoId());
    }

    @Test
    @DisplayName("Pena inexistente responde PENA_NOT_FOUND e nao grava")
    void penaInexistente() {
        when(penaRepository.findById(50L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class,
                () -> registroService.registrar(manha()));

        assertEquals("PENA_NOT_FOUND", ex.getCode());
        verify(registroRepository, never()).save(any());
    }

    @Test
    @DisplayName("Excluir guarda quem apagou, de quem e o que havia no registro")
    void excluirGuardaQuemEOQue() {
        Usuario apenado = new Usuario();
        apenado.setIdUsuario(7L);
        pena.setUsuario(apenado);
        RegistroDeTrabalho reg = registro();
        reg.setHorarioInicio(LocalTime.of(8, 0));
        reg.setHorarioSaida(LocalTime.of(12, 0));
        when(registroRepository.findByIdWithLock(30L)).thenReturn(Optional.of(reg));

        registroService.excluir(30L, new AdminAutenticado(3L, "Delegacia"));

        ArgumentCaptor<EventoAdministrativo> evento = ArgumentCaptor.forClass(EventoAdministrativo.class);
        verify(eventoRepository).save(evento.capture());
        verify(registroRepository).delete(reg);
        EventoAdministrativo e = evento.getValue();
        assertEquals(List.of(AcaoAdministrativa.REGISTRO_TRABALHO_EXCLUIDO, 3L, "Delegacia", 7L, 50L, relogio.instant()),
                List.of(e.getAcao(), e.getIdAdmin(), e.getAdminNome(), e.getIdUsuario(), e.getIdPena(), e.getDataHora()));
        assertTrue(e.getDetalhes().contains("10/02/2024: entrada 08:00, almoco -, volta -, saida 12:00") && e.getDetalhes().contains("240 minutos"), e.getDetalhes());
    }

    @Test
    @DisplayName("Excluir registro que nao existe responde 404 e nao guarda evento")
    void excluirInexistente() {
        when(registroRepository.findByIdWithLock(30L)).thenReturn(Optional.empty());

        assertEquals("REGISTRO_NOT_FOUND", assertThrows(DomainException.class,
                () -> registroService.excluir(30L, new AdminAutenticado(3L, "Delegacia"))).getCode());
        verify(eventoRepository, never()).save(any());
    }

    private static CadastroRegistroTrabalhoRequest manha() {
        return pedido("08:00", null, null, "12:00");
    }

    private static CadastroRegistroTrabalhoRequest pedido(String inicio, String almoco, String volta, String saida) {
        CadastroRegistroTrabalhoRequest req = new CadastroRegistroTrabalhoRequest();
        req.setPenaId(50L);
        req.setDataTrabalho(LocalDate.of(2026, 3, 2));
        req.setHorarioInicio(inicio);
        req.setHorarioAlmoco(almoco);
        req.setHorarioVolta(volta);
        req.setHorarioSaida(saida);
        return req;
    }

    private static Instituicao instituicao(long id) {
        Instituicao i = new Instituicao();
        i.setIdInstituicao(id);
        return i;
    }

    @Test
    void listarDePenaInexistenteE404() {
        when(penaRepository.existsById(99L)).thenReturn(false);

        assertEquals("PENA_NOT_FOUND", assertThrows(DomainException.class, () -> registroService.listarPorPena(99L)).getCode());
        assertEquals("PENA_NOT_FOUND", assertThrows(DomainException.class, () -> registroService.listarPorPenaEMes(99L, 2024, 2)).getCode());
    }

    @ParameterizedTest(name = "{0}/{1} vai de {2} a {3}")
    @CsvSource({
            "2024, 2,  2024-02-01, 2024-02-29",
            "2023, 2,  2023-02-01, 2023-02-28",
            "2024, 12, 2024-12-01, 2024-12-31"
    })
    void listarPorMesPegaDoPrimeiroAoUltimoDia(int ano, int mes, java.time.LocalDate inicio, java.time.LocalDate fim) {
        when(penaRepository.existsById(50L)).thenReturn(true);
        when(registroRepository.findByPena_IdPenaAndDataTrabalhoBetweenOrderByDataTrabalhoAsc(50L, inicio, fim))
                .thenReturn(java.util.List.of(registro()));

        assertEquals(1, registroService.listarPorPenaEMes(50L, ano, mes).size());
    }

    private RegistroDeTrabalho registro() {
        RegistroDeTrabalho r = new RegistroDeTrabalho();
        r.setPena(pena);
        r.setInstituicao(principal);
        r.setMinutosCumpridos(240);
        r.setDataTrabalho(java.time.LocalDate.of(2024, 2, 10));
        return r;
    }
}
