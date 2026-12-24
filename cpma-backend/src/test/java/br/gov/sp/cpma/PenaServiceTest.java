package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroPenaRequest;
import br.gov.sp.cpma.api.dto.PenaResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.entity.AcaoAdministrativa;
import br.gov.sp.cpma.domain.repository.EventoAdministrativoRepository;
import br.gov.sp.cpma.domain.entity.Instituicao;
import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.InstituicaoRepository;
import br.gov.sp.cpma.domain.repository.PenaRepository;
import br.gov.sp.cpma.domain.repository.RegistroDeTrabalhoRepository;
import br.gov.sp.cpma.domain.repository.UsuarioRepository;
import br.gov.sp.cpma.domain.service.PenaService;
import br.gov.sp.cpma.domain.util.CalculadoraExecucaoPenal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class PenaServiceTest {

    @Mock
    private PenaRepository penaRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private InstituicaoRepository instituicaoRepository;
    @Mock
    private RegistroDeTrabalhoRepository registroRepository;

    @Mock
    private EventoAdministrativoRepository eventoRepository;

    private static final AdminAutenticado ADMIN = new AdminAutenticado(1L, "Delegada");

    @Mock
    private br.gov.sp.cpma.domain.service.RegistroDeEventos eventos;

    @InjectMocks
    private PenaService penaService;

    private static final LocalDate INICIO = LocalDate.of(2026, 3, 2);

    private Pena pena;
    private Instituicao principal;

    @BeforeEach
    void setUp() {
        principal = instituicao(1L);
        pena = new Pena();
        pena.setIdPena(50L);
        pena.setInstituicaoPrincipal(principal);
        pena.setTipoPena("PSC");
        pena.setDataInicio(INICIO);
        pena.setDataTermino(LocalDate.of(2030, 1, 1));
        pena.setHorasSemanais(10);
        pena.setHorasTotais(200);
        pena.setDescricao("descricao antiga");
        pena.setDiasSemanaEHorariosDisponivel("seg a sex");
        pena.setAtividadesAcordadas("limpeza");
        pena.setInstituicoesVinculadas(new ArrayList<>(List.of(instituicao(2L))));
    }

    // ---------- atualizar ----------

    @Test
    @DisplayName("atualizar: pena inexistente responde PENA_NOT_FOUND e nao grava")
    void atualizarPenaInexistente() {
        when(penaRepository.findById(50L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> penaService.atualizar(50L, new CadastroPenaRequest()));

        assertEquals("PENA_NOT_FOUND", ex.getCode());
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        verify(penaRepository, never()).save(any());
    }

    @Test
    @DisplayName("atualizar: instituicao principal inexistente responde INSTITUICAO_NOT_FOUND e nao grava")
    void atualizarInstituicaoInexistente() {
        when(penaRepository.findById(50L)).thenReturn(Optional.of(pena));
        when(instituicaoRepository.findById(9L)).thenReturn(Optional.empty());
        CadastroPenaRequest req = new CadastroPenaRequest();
        req.setInstituicaoId(9L);

        DomainException ex = assertThrows(DomainException.class, () -> penaService.atualizar(50L, req));

        assertEquals("INSTITUICAO_NOT_FOUND", ex.getCode());
        verify(penaRepository, never()).save(any());
    }

    @Test
    @DisplayName("atualizar: pedido vazio mantem os campos, mas recalcula tempo e termino a partir da pena")
    void atualizarPedidoVazioMantemCampos() {
        stubPenaExistenteESave();

        PenaResponse res = penaService.atualizar(50L, new CadastroPenaRequest());

        assertEquals("PSC", pena.getTipoPena());
        assertEquals(INICIO, pena.getDataInicio());
        assertEquals("descricao antiga", pena.getDescricao());
        assertEquals("seg a sex", pena.getDiasSemanaEHorariosDisponivel());
        assertEquals("limpeza", pena.getAtividadesAcordadas());
        assertEquals(principal, pena.getInstituicaoPrincipal());
        assertEquals(List.of(2L), res.getInstituicoesVinculadasIds());
        assertEquals(200 / (10 * 4.0), pena.getTempoPena());
        assertEquals(CalculadoraExecucaoPenal.calcularDataTerminoEstimada(INICIO, 200, 10), pena.getDataTermino());
        verify(instituicaoRepository, never()).findById(any());
        verify(instituicaoRepository, never()).findAllById(anyList());
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    @DisplayName("atualizar: pedido completo troca todos os campos e usa o termino informado")
    void atualizarPedidoCompleto() {
        stubPenaExistenteESave();
        Instituicao novaPrincipal = instituicao(3L);
        when(instituicaoRepository.findById(3L)).thenReturn(Optional.of(novaPrincipal));
        when(instituicaoRepository.findAllById(List.of(4L, 5L))).thenReturn(List.of(instituicao(4L), instituicao(5L)));
        LocalDate novoInicio = LocalDate.of(2026, 5, 4);
        LocalDate termino = LocalDate.of(2027, 1, 1);
        CadastroPenaRequest req = new CadastroPenaRequest();
        req.setInstituicaoId(3L);
        req.setTipoPena("PRD");
        req.setDataInicio(novoInicio);
        req.setDataTermino(termino);
        req.setHorasSemanais(8);
        req.setHorasTotais(100);
        req.setDescricao("");
        req.setDiasSemanaEHorariosDisponivel("sabados");
        req.setAtividadesAcordadas("jardinagem");
        req.setOutrasInstituicoesIds(List.of(4L, 5L));

        PenaResponse res = penaService.atualizar(50L, req);

        assertEquals(novaPrincipal, pena.getInstituicaoPrincipal());
        assertEquals("PRD", pena.getTipoPena());
        assertEquals(novoInicio, pena.getDataInicio());
        assertEquals(termino, pena.getDataTermino());
        assertEquals(8, pena.getHorasSemanais());
        assertEquals(100, pena.getHorasTotais());
        assertEquals(100 / (8 * 4.0), pena.getTempoPena());
        assertEquals("", pena.getDescricao());
        assertEquals("sabados", pena.getDiasSemanaEHorariosDisponivel());
        assertEquals("jardinagem", pena.getAtividadesAcordadas());
        assertEquals(List.of(4L, 5L), res.getInstituicoesVinculadasIds());
    }

    @Test
    @DisplayName("atualizar: tipo de pena em branco nao apaga o tipo atual")
    void atualizarTipoEmBrancoMantem() {
        stubPenaExistenteESave();
        CadastroPenaRequest req = new CadastroPenaRequest();
        req.setTipoPena("  ");

        penaService.atualizar(50L, req);

        assertEquals("PSC", pena.getTipoPena());
    }

    @Test
    @DisplayName("atualizar: lista vazia de outras instituicoes desfaz os vinculos")
    void atualizarListaVaziaDesvincula() {
        stubPenaExistenteESave();
        when(instituicaoRepository.findAllById(List.of())).thenReturn(List.of());
        CadastroPenaRequest req = new CadastroPenaRequest();
        req.setOutrasInstituicoesIds(List.of());

        PenaResponse res = penaService.atualizar(50L, req);

        assertTrue(res.getInstituicoesVinculadasIds().isEmpty());
    }

    @Test
    @DisplayName("atualizar: sem inicio e sem termino, o termino fica vazio")
    void atualizarSemInicioFicaSemTermino() {
        pena.setDataInicio(null);
        stubPenaExistenteESave();

        penaService.atualizar(50L, new CadastroPenaRequest());

        assertNull(pena.getDataTermino());
    }

    // ---------- cadastrar ----------

    @Test
    @DisplayName("cadastrar: apenado inexistente responde USUARIO_NOT_FOUND antes de olhar a instituicao")
    void cadastrarApenadoInexistente() {
        when(usuarioRepository.findByIdWithLock(7L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> penaService.cadastrar(pedidoCadastro()));

        assertEquals("USUARIO_NOT_FOUND", ex.getCode());
        verifyNoInteractions(instituicaoRepository);
    }

    @Test
    @DisplayName("cadastrar: instituicao inexistente responde INSTITUICAO_NOT_FOUND")
    void cadastrarInstituicaoInexistente() {
        when(usuarioRepository.findByIdWithLock(7L)).thenReturn(Optional.of(usuario()));
        when(instituicaoRepository.findById(1L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> penaService.cadastrar(pedidoCadastro()));

        assertEquals("INSTITUICAO_NOT_FOUND", ex.getCode());
        verify(penaRepository, never()).save(any());
    }

    @Test
    @DisplayName("B58: outra instituicao inexistente responde INSTITUICAO_NOT_FOUND com o id, e a pena nao e gravada")
    void cadastrarOutraInstituicaoInexistente() {
        when(usuarioRepository.findByIdWithLock(7L)).thenReturn(Optional.of(usuario()));
        when(instituicaoRepository.findById(1L)).thenReturn(Optional.of(instituicao(1L)));
        when(instituicaoRepository.findAllById(List.of(4L, 99L))).thenReturn(List.of(instituicao(4L)));
        CadastroPenaRequest req = pedidoCadastro();
        req.setOutrasInstituicoesIds(List.of(4L, 99L));

        DomainException ex = assertThrows(DomainException.class, () -> penaService.cadastrar(req));

        assertEquals("INSTITUICAO_NOT_FOUND", ex.getCode());
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertTrue(ex.getMessage().contains("99"), ex.getMessage());
        verify(penaRepository, never()).save(any());
    }

    @Test
    @DisplayName("B58: a mesma instituicao repetida na lista nao conta como inexistente")
    void cadastrarOutraInstituicaoRepetida() {
        when(usuarioRepository.findByIdWithLock(7L)).thenReturn(Optional.of(usuario()));
        when(instituicaoRepository.findById(1L)).thenReturn(Optional.of(instituicao(1L)));
        when(instituicaoRepository.findAllById(List.of(4L, 4L))).thenReturn(List.of(instituicao(4L)));
        when(penaRepository.save(any(Pena.class))).thenAnswer(inv -> inv.getArgument(0));
        CadastroPenaRequest req = pedidoCadastro();
        req.setOutrasInstituicoesIds(List.of(4L, 4L));

        assertEquals(1, penaService.cadastrar(req).getInstituicoesVinculadasIds().size());
    }

    @Test
    @DisplayName("cadastrar: grava a pena, calcula tempo e termino e da ao apenado o proximo codigo")
    void cadastrarGravaPenaECodigo() {
        Usuario usuario = usuario();
        when(usuarioRepository.findByIdWithLock(7L)).thenReturn(Optional.of(usuario));
        when(instituicaoRepository.findById(1L)).thenReturn(Optional.of(principal));
        when(penaRepository.countByUsuario_IdUsuario(7L)).thenReturn(1);
        when(penaRepository.save(any(Pena.class))).thenAnswer(inv -> inv.getArgument(0));

        PenaResponse res = penaService.cadastrar(pedidoCadastro());

        assertEquals("1b", usuario.getCodigo());
        assertEquals(200 / (10 * 4.0), res.getTempoPena());
        assertEquals(CalculadoraExecucaoPenal.calcularDataTerminoEstimada(INICIO, 200, 10), res.getDataTermino());
        assertTrue(res.getInstituicoesVinculadasIds().isEmpty());
        InOrder ordem = inOrder(penaRepository, usuarioRepository);
        ordem.verify(penaRepository).save(any(Pena.class));
        ordem.verify(usuarioRepository).save(usuario);
    }

    private static final UUID CHAVE = UUID.fromString("6f1c2a52-0f7e-4a51-9a55-3f0f4a6b7c10");

    /** A pena que o primeiro envio de pedidoCadastro() gravou. */
    private void stubJaCadastrada() {
        pena.setUsuario(usuario());
        pena.setDescricao(null);
        pena.setDiasSemanaEHorariosDisponivel(null);
        pena.setAtividadesAcordadas(null);
        pena.setInstituicoesVinculadas(new ArrayList<>());
        when(usuarioRepository.findByIdWithLock(7L)).thenReturn(Optional.of(usuario()));
        when(penaRepository.findByChaveIdempotencia(CHAVE)).thenReturn(Optional.of(pena));
    }

    @Test
    @DisplayName("cadastrar: reenvio com a mesma chave devolve a pena ja criada, sem gravar nem avancar o codigo")
    void cadastrarReenvioDevolveAMesmaPena() {
        stubJaCadastrada();
        CadastroPenaRequest req = pedidoCadastro();
        req.setChaveIdempotencia(CHAVE);

        assertEquals(50L, penaService.cadastrar(req).getIdPena());
        req.setDataTermino(pena.getDataTermino()); // a estimativa pode ter chegado entre um envio e outro
        assertEquals(50L, penaService.cadastrar(req).getIdPena());

        verify(penaRepository, never()).save(any());
        verify(usuarioRepository, never()).save(any());
    }

    static Stream<Consumer<CadastroPenaRequest>> alteracoes() {
        return Stream.of(
                r -> r.setInstituicaoId(2L), r -> r.setTipoPena("PRD"), r -> r.setDataInicio(INICIO.plusDays(1)),
                r -> r.setDataTermino(INICIO), r -> r.setDescricao("x"), r -> r.setDiasSemanaEHorariosDisponivel("x"),
                r -> r.setAtividadesAcordadas("x"), r -> r.setHorasSemanais(9), r -> r.setHorasTotais(201),
                r -> r.setOutrasInstituicoesIds(List.of(2L)));
    }

    @ParameterizedTest
    @MethodSource("alteracoes")
    @DisplayName("cadastrar: mesma chave com qualquer dado diferente e recusada")
    void cadastrarMesmaChaveComOutrosDados(Consumer<CadastroPenaRequest> alteracao) {
        stubJaCadastrada();
        CadastroPenaRequest req = pedidoCadastro();
        req.setChaveIdempotencia(CHAVE);
        alteracao.accept(req);

        assertEquals("PENA_JA_CADASTRADA", assertThrows(DomainException.class, () -> penaService.cadastrar(req)).getCode());
        verify(penaRepository, never()).save(any());
    }

    // ---------- excluir ----------

    @Test
    @DisplayName("excluir sem jornada: registra quem excluiu, desfaz vinculos e apaga a pena")
    void excluirSemJornada() {
        when(penaRepository.findById(50L)).thenReturn(Optional.of(pena));

        penaService.excluir(50L, ADMIN);

        assertTrue(pena.getInstituicoesVinculadas().isEmpty());
        InOrder ordem = inOrder(eventoRepository, penaRepository);
        ordem.verify(eventoRepository).save(argThat(e -> e.getAcao() == AcaoAdministrativa.PENA_EXCLUIDA && e.getIdPena() == 50L && e.getIdAdmin() == 1L));
        ordem.verify(penaRepository).delete(pena);
    }

    @Test
    @DisplayName("excluir: com jornada responde PENA_COM_JORNADA (409) e nao apaga")
    void excluirComJornada() {
        when(penaRepository.findById(50L)).thenReturn(Optional.of(pena));
        when(registroRepository.existsByPena_IdPena(50L)).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class, () -> penaService.excluir(50L, ADMIN));

        assertEquals("PENA_COM_JORNADA", ex.getCode());
        verify(penaRepository, never()).delete(any());
        verifyNoInteractions(eventoRepository);
    }

    @Test
    @DisplayName("excluir: pena inexistente responde PENA_NOT_FOUND")
    void excluirPenaInexistente() {
        when(penaRepository.findById(50L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> penaService.excluir(50L, ADMIN));

        assertEquals("PENA_NOT_FOUND", ex.getCode());
        verifyNoInteractions(registroRepository);
    }

    // ---------- apoio ----------

    private void stubPenaExistenteESave() {
        when(penaRepository.findById(50L)).thenReturn(Optional.of(pena));
        when(penaRepository.save(pena)).thenReturn(pena);
    }

    private CadastroPenaRequest pedidoCadastro() {
        CadastroPenaRequest req = new CadastroPenaRequest();
        req.setUsuarioId(7L);
        req.setInstituicaoId(1L);
        req.setTipoPena("PSC");
        req.setDataInicio(INICIO);
        req.setHorasSemanais(10);
        req.setHorasTotais(200);
        req.setOutrasInstituicoesIds(List.of());
        return req;
    }

    private static Usuario usuario() {
        Usuario u = new Usuario();
        u.setIdUsuario(7L);
        u.setCodigo("1a");
        return u;
    }

    private static Instituicao instituicao(long id) {
        Instituicao i = new Instituicao();
        i.setIdInstituicao(id);
        return i;
    }

    @Test
    void listarPenasDeApenadoInexistenteE404() {
        when(usuarioRepository.existsById(99L)).thenReturn(false);

        DomainException erro = assertThrows(DomainException.class, () -> penaService.listarPorUsuario(99L));

        assertEquals("USUARIO_NOT_FOUND", erro.getCode());
        verify(penaRepository, never()).findByUsuario_IdUsuarioOrderByDataInicioDescIdPenaDesc(any());
    }

    // ---------- evento do que o administrador fez (B19) ----------

    static Stream<Consumer<CadastroPenaRequest>> camposDeTexto() {
        return Stream.of(
                req -> req.setDescricao("mudou"),
                req -> req.setDiasSemanaEHorariosDisponivel("mudou"),
                req -> req.setAtividadesAcordadas("mudou"));
    }

    @ParameterizedTest
    @MethodSource("camposDeTexto")
    @DisplayName("evento: mudar so a descricao, os dias ou as atividades tambem fica registrado")
    void eventoCamposDeTexto(Consumer<CadastroPenaRequest> alteracao) {
        String depois = depoisDaEdicao(alteracao);

        assertTrue(depois.contains("mudou"), depois);
    }

    @Test
    @DisplayName("evento: mudar so as outras instituicoes fica registrado")
    void eventoOutrasInstituicoes() {
        Instituicao horta = instituicao(4L);
        horta.setNome("Horta");
        when(instituicaoRepository.findAllById(List.of(4L))).thenReturn(List.of(horta));

        String depois = depoisDaEdicao(req -> req.setOutrasInstituicoesIds(List.of(4L)));

        assertTrue(depois.contains("Horta"), depois);
    }

    @Test
    @DisplayName("evento: salvar sem mudar nada nao grava edicao")
    void eventoSemMudanca() {
        stubPenaExistenteESave();
        penaService.atualizar(50L, new CadastroPenaRequest());
        org.mockito.Mockito.clearInvocations(eventos);

        penaService.atualizar(50L, new CadastroPenaRequest());

        verifyNoInteractions(eventos);
    }

    /** Edita so o que {@code alteracao} muda (o termino ja estava calculado) e devolve o "Depois" do evento. */
    private String depoisDaEdicao(Consumer<CadastroPenaRequest> alteracao) {
        stubPenaExistenteESave();
        penaService.atualizar(50L, new CadastroPenaRequest());
        org.mockito.Mockito.clearInvocations(eventos);
        CadastroPenaRequest req = new CadastroPenaRequest();
        alteracao.accept(req);

        penaService.atualizar(50L, req);

        org.mockito.ArgumentCaptor<String> detalhes = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(eventos).registrar(org.mockito.ArgumentMatchers.eq(AcaoAdministrativa.PENA_EDITADA), any(),
                org.mockito.ArgumentMatchers.eq(50L), detalhes.capture());
        return detalhes.getValue().split("Depois: ")[1];
    }
}
