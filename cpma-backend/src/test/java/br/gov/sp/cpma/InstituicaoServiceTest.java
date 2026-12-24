package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroInstituicaoRequest;
import br.gov.sp.cpma.api.dto.DisponibilidadeDTO;
import br.gov.sp.cpma.api.dto.InstituicaoResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.entity.DisponibilidadeInstituicao;
import br.gov.sp.cpma.domain.entity.Instituicao;
import br.gov.sp.cpma.domain.entity.TipoInstituicao;
import br.gov.sp.cpma.domain.repository.DisponibilidadeInstituicaoRepository;
import br.gov.sp.cpma.domain.repository.InstituicaoRepository;
import br.gov.sp.cpma.domain.repository.PenaRepository;
import br.gov.sp.cpma.domain.repository.TipoInstituicaoRepository;
import br.gov.sp.cpma.domain.service.InstituicaoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class InstituicaoServiceTest {

    @Mock
    private InstituicaoRepository instituicaoRepository;
    @Mock
    private TipoInstituicaoRepository tipoInstituicaoRepository;
    @Mock
    private DisponibilidadeInstituicaoRepository disponibilidadeRepository;
    @Mock
    private PenaRepository penaRepository;

    @InjectMocks
    private InstituicaoService instituicaoService;

    private TipoInstituicao tipo;
    private Instituicao existente;

    @BeforeEach
    void setUp() {
        tipo = new TipoInstituicao();
        tipo.setIdTipo(1L);
        tipo.setTipo("Filantropica");
        existente = new Instituicao();
        existente.setIdInstituicao(20L);
        existente.setNome("Nome antigo");
        existente.setTelefone("tel antigo");
    }

    // ---------- cadastrar ----------

    @Test
    @DisplayName("cadastrar: tipo inexistente responde TIPO_INSTITUICAO_NOT_FOUND e nao grava")
    void cadastrarTipoInexistente() {
        when(tipoInstituicaoRepository.findById(1L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> instituicaoService.cadastrar(pedido(true)));

        assertEquals("TIPO_INSTITUICAO_NOT_FOUND", ex.getCode());
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        verify(instituicaoRepository, never()).save(any());
    }

    @Test
    @DisplayName("cadastrar: grava a instituicao e cada disponibilidade ligada a ela, e devolve as disponibilidades do pedido")
    void cadastrarComDisponibilidades() {
        when(tipoInstituicaoRepository.findById(1L)).thenReturn(Optional.of(tipo));
        when(instituicaoRepository.save(any(Instituicao.class))).thenAnswer(inv -> {
            Instituicao i = inv.getArgument(0);
            i.setIdInstituicao(30L);
            return i;
        });
        CadastroInstituicaoRequest req = pedido(true);

        InstituicaoResponse res = instituicaoService.cadastrar(req);

        ArgumentCaptor<Instituicao> gravada = ArgumentCaptor.forClass(Instituicao.class);
        verify(instituicaoRepository).save(gravada.capture());
        assertCamposDoPedido(gravada.getValue());
        assertDisponibilidadesGravadas(gravada.getValue());
        assertEquals(req.getDisponibilidades(), res.getDisponibilidades());
    }

    @Test
    @DisplayName("cadastrar: sem disponibilidades, nao toca no repositorio delas e devolve lista vazia")
    void cadastrarSemDisponibilidades() {
        when(tipoInstituicaoRepository.findById(1L)).thenReturn(Optional.of(tipo));
        when(instituicaoRepository.save(any(Instituicao.class))).thenAnswer(inv -> inv.getArgument(0));

        InstituicaoResponse res = instituicaoService.cadastrar(pedido(false));

        assertTrue(res.getDisponibilidades().isEmpty());
        verifyNoInteractions(disponibilidadeRepository);
    }

    // ---------- atualizar ----------

    @Test
    @DisplayName("atualizar: instituicao inexistente responde INSTITUICAO_NOT_FOUND antes de olhar o tipo")
    void atualizarInexistente() {
        when(instituicaoRepository.findById(20L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> instituicaoService.atualizar(20L, pedido(true)));

        assertEquals("INSTITUICAO_NOT_FOUND", ex.getCode());
        verifyNoInteractions(tipoInstituicaoRepository);
    }

    @Test
    @DisplayName("atualizar: tipo inexistente responde TIPO_INSTITUICAO_NOT_FOUND")
    void atualizarTipoInexistente() {
        when(instituicaoRepository.findById(20L)).thenReturn(Optional.of(existente));
        when(tipoInstituicaoRepository.findById(1L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> instituicaoService.atualizar(20L, pedido(true)));

        assertEquals("TIPO_INSTITUICAO_NOT_FOUND", ex.getCode());
        verify(instituicaoRepository, never()).save(any());
    }

    @Test
    @DisplayName("atualizar: sobrescreve os campos (ate com nulo) e troca as disponibilidades pelas do pedido")
    void atualizarTrocaDisponibilidades() {
        when(instituicaoRepository.findById(20L)).thenReturn(Optional.of(existente));
        when(tipoInstituicaoRepository.findById(1L)).thenReturn(Optional.of(tipo));
        when(instituicaoRepository.save(existente)).thenReturn(existente);
        CadastroInstituicaoRequest req = pedido(true);
        req.setTelefone(null);

        InstituicaoResponse res = instituicaoService.atualizar(20L, req);

        assertEquals("Lar Sao Vicente", existente.getNome());
        assertNull(existente.getTelefone());
        assertSame(tipo, existente.getTipo());
        assertDisponibilidadesGravadas(existente);
        assertEquals(req.getDisponibilidades(), res.getDisponibilidades());
        InOrder ordem = inOrder(instituicaoRepository, disponibilidadeRepository);
        ordem.verify(instituicaoRepository).save(existente);
        ordem.verify(disponibilidadeRepository).deleteByInstituicao_IdInstituicao(20L);
        ordem.verify(disponibilidadeRepository, times(2)).save(any(DisponibilidadeInstituicao.class));
    }

    @Test
    @DisplayName("B64: atualizar sem a lista de disponibilidades (nula) mantem as gravadas e as devolve")
    void atualizarSemDisponibilidadesMantemAsAtuais() {
        when(instituicaoRepository.findById(20L)).thenReturn(Optional.of(existente));
        when(tipoInstituicaoRepository.findById(1L)).thenReturn(Optional.of(tipo));
        when(instituicaoRepository.save(existente)).thenReturn(existente);
        DisponibilidadeInstituicao gravada = new DisponibilidadeInstituicao();
        gravada.setDiaSemana("QUARTA");
        gravada.setHoraInicio1("09:00");
        when(disponibilidadeRepository.findByInstituicao_IdInstituicao(20L)).thenReturn(List.of(gravada));

        InstituicaoResponse res = instituicaoService.atualizar(20L, pedido(false));

        assertEquals(List.of("QUARTA"), res.getDisponibilidades().stream().map(DisponibilidadeDTO::getDiaSemana).toList());
        verify(disponibilidadeRepository, never()).deleteByInstituicao_IdInstituicao(any());
        verify(disponibilidadeRepository, never()).save(any());
    }

    @Test
    @DisplayName("B64: atualizar com lista vazia apaga as disponibilidades e devolve lista vazia")
    void atualizarComListaVaziaApagaAsAtuais() {
        when(instituicaoRepository.findById(20L)).thenReturn(Optional.of(existente));
        when(tipoInstituicaoRepository.findById(1L)).thenReturn(Optional.of(tipo));
        when(instituicaoRepository.save(existente)).thenReturn(existente);
        CadastroInstituicaoRequest req = pedido(false);
        req.setDisponibilidades(List.of());

        InstituicaoResponse res = instituicaoService.atualizar(20L, req);

        assertTrue(res.getDisponibilidades().isEmpty());
        verify(disponibilidadeRepository).deleteByInstituicao_IdInstituicao(20L);
        verify(disponibilidadeRepository, never()).save(any());
    }

    // ---------- excluir ----------

    @Test
    @DisplayName("excluir: instituicao inexistente responde INSTITUICAO_NOT_FOUND")
    void excluirInexistente() {
        when(instituicaoRepository.findById(20L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> instituicaoService.excluir(20L));

        assertEquals("INSTITUICAO_NOT_FOUND", ex.getCode());
    }

    @Test
    @DisplayName("excluir: instituicao principal de alguma pena responde INSTITUICAO_IN_USE (409) e nao apaga")
    void excluirPrincipalEmUso() {
        when(instituicaoRepository.findById(20L)).thenReturn(Optional.of(existente));
        when(penaRepository.existsByInstituicaoPrincipal_IdInstituicao(20L)).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class, () -> instituicaoService.excluir(20L));

        assertEquals("INSTITUICAO_IN_USE", ex.getCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        verify(penaRepository, never()).existsByInstituicoesVinculadas_IdInstituicao(any());
        verifyNoInteractions(disponibilidadeRepository);
        verify(instituicaoRepository, never()).delete(any());
    }

    @Test
    @DisplayName("excluir: instituicao vinculada a alguma pena responde INSTITUICAO_IN_USE")
    void excluirVinculadaEmUso() {
        when(instituicaoRepository.findById(20L)).thenReturn(Optional.of(existente));
        when(penaRepository.existsByInstituicoesVinculadas_IdInstituicao(20L)).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class, () -> instituicaoService.excluir(20L));

        assertEquals("INSTITUICAO_IN_USE", ex.getCode());
        verify(instituicaoRepository, never()).delete(any());
    }

    @Test
    @DisplayName("excluir: sem penas, apaga as disponibilidades e depois a instituicao")
    void excluirLivre() {
        when(instituicaoRepository.findById(20L)).thenReturn(Optional.of(existente));

        instituicaoService.excluir(20L);

        InOrder ordem = inOrder(disponibilidadeRepository, instituicaoRepository);
        ordem.verify(disponibilidadeRepository).deleteByInstituicao_IdInstituicao(20L);
        ordem.verify(instituicaoRepository).delete(existente);
    }

    // ---------- listarTodos ----------

    @Test
    @DisplayName("listarTodos: em ordem de nome, cada instituicao com suas disponibilidades")
    void listarTodosComDisponibilidades() {
        Instituicao outra = new Instituicao();
        outra.setIdInstituicao(21L);
        when(instituicaoRepository.findByOrderByNomeAsc()).thenReturn(List.of(existente, outra));
        DisponibilidadeInstituicao d = new DisponibilidadeInstituicao();
        d.setDiaSemana("SEGUNDA");
        d.setHoraInicio1("08:00");
        d.setHoraFim1("12:00");
        when(disponibilidadeRepository.findByInstituicao_IdInstituicao(20L)).thenReturn(List.of(d));
        when(disponibilidadeRepository.findByInstituicao_IdInstituicao(21L)).thenReturn(List.of());

        List<InstituicaoResponse> res = instituicaoService.listarTodos();

        assertEquals(2, res.size());
        DisponibilidadeDTO dto = res.get(0).getDisponibilidades().get(0);
        assertEquals("SEGUNDA", dto.getDiaSemana());
        assertEquals("08:00", dto.getHoraInicio1());
        assertEquals("12:00", dto.getHoraFim1());
        assertNull(dto.getHoraInicio2());
        assertTrue(res.get(1).getDisponibilidades().isEmpty());
    }

    // ---------- apoio ----------

    private static CadastroInstituicaoRequest pedido(boolean comDisponibilidades) {
        CadastroInstituicaoRequest req = new CadastroInstituicaoRequest();
        req.setNome("Lar Sao Vicente");
        req.setEndereco("Rua B, 2");
        req.setCidade("Sorocaba");
        req.setUf("SP");
        req.setBairro("Centro");
        req.setCep("18000000");
        req.setResponsavel("Maria");
        req.setTelefone("1533333333");
        req.setTipoId(1L);
        if (comDisponibilidades) {
            req.setDisponibilidades(List.of(
                    new DisponibilidadeDTO("SEGUNDA", "08:00", "12:00", "13:00", "17:00"),
                    new DisponibilidadeDTO("TERCA", "08:00", "12:00", null, null)));
        }
        return req;
    }

    private void assertCamposDoPedido(Instituicao i) {
        assertEquals("Lar Sao Vicente", i.getNome());
        assertEquals("Rua B, 2", i.getEndereco());
        assertEquals("Sorocaba", i.getCidade());
        assertEquals("SP", i.getUf());
        assertEquals("Centro", i.getBairro());
        assertEquals("18000000", i.getCep());
        assertEquals("Maria", i.getResponsavel());
        assertEquals("1533333333", i.getTelefone());
        assertSame(tipo, i.getTipo());
    }

    private void assertDisponibilidadesGravadas(Instituicao dona) {
        ArgumentCaptor<DisponibilidadeInstituicao> gravadas = ArgumentCaptor.forClass(DisponibilidadeInstituicao.class);
        verify(disponibilidadeRepository, times(2)).save(gravadas.capture());
        DisponibilidadeInstituicao seg = gravadas.getAllValues().get(0);
        assertSame(dona, seg.getInstituicao());
        assertEquals("SEGUNDA", seg.getDiaSemana());
        assertEquals("08:00", seg.getHoraInicio1());
        assertEquals("12:00", seg.getHoraFim1());
        assertEquals("13:00", seg.getHoraInicio2());
        assertEquals("17:00", seg.getHoraFim2());
        DisponibilidadeInstituicao ter = gravadas.getAllValues().get(1);
        assertEquals("TERCA", ter.getDiaSemana());
        assertNull(ter.getHoraInicio2());
    }
}
