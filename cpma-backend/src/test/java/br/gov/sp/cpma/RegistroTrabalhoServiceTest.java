package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroRegistroTrabalhoRequest;
import br.gov.sp.cpma.api.dto.RegistroTrabalhoResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.entity.Instituicao;
import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.RegistroDeTrabalho;
import br.gov.sp.cpma.domain.repository.InstituicaoRepository;
import br.gov.sp.cpma.domain.repository.PenaRepository;
import br.gov.sp.cpma.domain.repository.RegistroDeTrabalhoRepository;
import br.gov.sp.cpma.domain.service.RegistroTrabalhoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    private InstituicaoRepository instituicaoRepository;

    @InjectMocks
    private RegistroTrabalhoService registroService;

    private Pena pena;
    private Instituicao principal;

    @BeforeEach
    void setUp() {
        principal = instituicao(1L);
        pena = new Pena();
        pena.setIdPena(50L);
        pena.setInstituicaoPrincipal(principal);
        lenient().when(penaRepository.findById(50L)).thenReturn(Optional.of(pena));
        lenient().when(registroRepository.save(any(RegistroDeTrabalho.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("Horas informadas valem, mesmo com horarios preenchidos")
    void horasInformadasValem() {
        CadastroRegistroTrabalhoRequest req = pedido(3.5, "08:00", "12:00", "13:00", "17:00");

        assertEquals(3.5, registroService.registrar(req).getHorasCumpridas());
    }

    @ParameterizedTest(name = "horas {0} e turnos {1}/{2}/{3}/{4} -> {5}")
    @CsvSource({
            ",    08:00,    12:00,    13:00, 17:00, 8.0",
            "0,   08:00,    12:00,    13:00, 17:00, 8.0",
            "-1,  08:00,    12:00,    13:00, 17:00, 8.0",
            ",    08:00:00, 12:00:00, ,      ,      4.0",
            ",    ' 08:00', '',       '',    17:00, 9.0",
            ",    ,         ,         ,      ,      0.0"
    })
    void semHorasCalculaPelosTurnos(Double horas, String inicio, String almoco, String volta, String saida, double esperado) {
        RegistroTrabalhoResponse res = registroService.registrar(pedido(horas, inicio, almoco, volta, saida));

        assertEquals(esperado, res.getHorasCumpridas());
    }

    @Test
    @DisplayName("Grava os horarios como vieram no pedido")
    void gravaHorariosComoVieram() {
        RegistroTrabalhoResponse res = registroService.registrar(pedido(null, "08:00:00", "12:00", null, ""));

        assertEquals("08:00:00", res.getHorarioInicio());
    }

    @Test
    @DisplayName("Instituicao informada e existente e a do registro")
    void instituicaoInformada() {
        when(instituicaoRepository.findById(2L)).thenReturn(Optional.of(instituicao(2L)));
        CadastroRegistroTrabalhoRequest req = pedido(4.0, null, null, null, null);
        req.setInstituicaoId(2L);

        assertEquals(2L, registroService.registrar(req).getInstituicaoId());
    }

    @Test
    @DisplayName("Instituicao inexistente ou ausente cai na instituicao principal da pena")
    void instituicaoCaiNaPrincipal() {
        when(instituicaoRepository.findById(9L)).thenReturn(Optional.empty());
        CadastroRegistroTrabalhoRequest inexistente = pedido(4.0, null, null, null, null);
        inexistente.setInstituicaoId(9L);

        assertEquals(1L, registroService.registrar(inexistente).getInstituicaoId());
        assertEquals(1L, registroService.registrar(pedido(4.0, null, null, null, null)).getInstituicaoId());
    }

    @Test
    @DisplayName("Pena inexistente responde PENA_NOT_FOUND e nao grava")
    void penaInexistente() {
        when(penaRepository.findById(50L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class,
                () -> registroService.registrar(pedido(4.0, null, null, null, null)));

        assertEquals("PENA_NOT_FOUND", ex.getCode());
        verify(registroRepository, never()).save(any());
    }

    private static CadastroRegistroTrabalhoRequest pedido(Double horas, String inicio, String almoco, String volta, String saida) {
        CadastroRegistroTrabalhoRequest req = new CadastroRegistroTrabalhoRequest();
        req.setPenaId(50L);
        req.setDataTrabalho(LocalDate.of(2026, 3, 2));
        req.setHorasCumpridas(horas);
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
}
