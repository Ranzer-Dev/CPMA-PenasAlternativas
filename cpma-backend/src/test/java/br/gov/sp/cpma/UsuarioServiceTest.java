package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroUsuarioRequest;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.entity.AcaoAdministrativa;
import br.gov.sp.cpma.domain.repository.EventoAdministrativoRepository;
import br.gov.sp.cpma.domain.entity.Administrador;
import br.gov.sp.cpma.domain.entity.Instituicao;
import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.AdministradorRepository;
import br.gov.sp.cpma.domain.repository.CodigoAcessoApenadoRepository;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import br.gov.sp.cpma.domain.repository.PenaRepository;
import br.gov.sp.cpma.domain.repository.RegistroDeTrabalhoRepository;
import br.gov.sp.cpma.domain.repository.UsuarioRepository;
import br.gov.sp.cpma.domain.service.UsuarioService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class UsuarioServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private AdministradorRepository administradorRepository;
    @Mock
    private PenaRepository penaRepository;
    @Mock
    private RegistroDeTrabalhoRepository registroRepository;
    @Mock
    private CodigoAcessoApenadoRepository codigoAcessoRepository;
    @Mock
    private LogAcessoApenadoRepository logAcessoRepository;

    @Mock
    private EventoAdministrativoRepository eventoRepository;

    private static final AdminAutenticado ADMIN = new AdminAutenticado(1L, "Delegada");

    @Mock
    private br.gov.sp.cpma.domain.service.RegistroDeEventos eventos;

    @InjectMocks
    private UsuarioService usuarioService;

    private Usuario usuario;
    private Administrador admin;

    @BeforeEach
    void setUp() {
        admin = new Administrador();
        admin.setIdAdmin(1L);
        usuario = new Usuario();
        usuario.setIdUsuario(7L);
        usuario.setNome("Carlos Silva");
        usuario.setCpf("52998224725");
        usuario.setCodigo("1a");
        usuario.setNacionalidade("Brasileira");
        usuario.setFoto("foto-antiga");
        usuario.setAdministrador(admin);
    }

    // ---------- cadastrar ----------

    @Test
    @DisplayName("cadastrar: CPF repetido responde CPF_ALREADY_EXISTS (409) antes das outras checagens")
    void cadastrarCpfRepetido() {
        when(usuarioRepository.existsByCpf("12345678909")).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class, () -> usuarioService.cadastrar(pedido()));

        assertEquals("CPF_ALREADY_EXISTS", ex.getCode());
        assertEquals("Ja existe um apenado cadastrado com este CPF.", ex.getMessage());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        verifyNoInteractions(administradorRepository);
    }

    @Test
    @DisplayName("cadastrar: administrador inexistente responde ADMIN_NOT_FOUND (404)")
    void cadastrarAdminInexistente() {
        when(administradorRepository.findById(1L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> usuarioService.cadastrar(pedido()));

        assertEquals("ADMIN_NOT_FOUND", ex.getCode());
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    @DisplayName("cadastrar: grava todos os campos do pedido com o administrador responsavel")
    void cadastrarGravaTodosOsCampos() {
        when(administradorRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        usuarioService.cadastrar(pedido());

        org.mockito.ArgumentCaptor<Usuario> gravado = org.mockito.ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository).save(gravado.capture());
        assertCamposDoPedido(gravado.getValue());
        assertEquals("Portuguesa", gravado.getValue().getNacionalidade());
        assertEquals("foto-nova", gravado.getValue().getFoto());
        assertSame(admin, gravado.getValue().getAdministrador());
    }

    // ---------- atualizar ----------

    @Test
    @DisplayName("atualizar: apenado inexistente responde USUARIO_NOT_FOUND com o id na mensagem")
    void atualizarInexistente() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> usuarioService.atualizar(7L, pedido()));

        assertEquals("USUARIO_NOT_FOUND", ex.getCode());
        assertEquals("Apenado nao encontrado com o ID fornecido: 7", ex.getMessage());
    }

    @Test
    @DisplayName("atualizar: CPF trocado para um ja usado responde CPF_ALREADY_EXISTS")
    void atualizarCpfDeOutro() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.existsByCpf("12345678909")).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class, () -> usuarioService.atualizar(7L, pedido()));

        assertEquals("CPF_ALREADY_EXISTS", ex.getCode());
        assertEquals("Ja existe outro apenado cadastrado com este CPF.", ex.getMessage());
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    @DisplayName("atualizar: CPF igual ao atual nao consulta duplicidade")
    void atualizarSemTrocarCpf() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.saveAndFlush(usuario)).thenReturn(usuario);
        CadastroUsuarioRequest req = pedido();
        req.setCpf("52998224725");

        usuarioService.atualizar(7L, req);

        verify(usuarioRepository, never()).existsByCpf(anyString());
    }

    @Test
    @DisplayName("atualizar: sobrescreve os campos (ate com nulo), mas mantem nacionalidade nula, foto nula e administrador")
    void atualizarSobrescreveCampos() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.saveAndFlush(usuario)).thenReturn(usuario);
        CadastroUsuarioRequest req = pedido();
        req.setNacionalidade(null);
        req.setFoto(null);
        req.setTelefone(null);
        req.setAdminId(99L);

        usuarioService.atualizar(7L, req);

        assertCamposDoPedido(usuario, null);
        assertEquals("Brasileira", usuario.getNacionalidade());
        assertEquals("foto-antiga", usuario.getFoto());
        assertSame(admin, usuario.getAdministrador());
        verifyNoInteractions(administradorRepository);
    }

    @Test
    @DisplayName("atualizar: nacionalidade e foto informadas sao trocadas")
    void atualizarTrocaNacionalidadeEFoto() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.saveAndFlush(usuario)).thenReturn(usuario);

        usuarioService.atualizar(7L, pedido());

        assertEquals("Portuguesa", usuario.getNacionalidade());
        assertEquals("foto-nova", usuario.getFoto());
    }

    @Test
    @DisplayName("B20: foto vazia remove a foto do apenado")
    void atualizarFotoVaziaRemove() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.saveAndFlush(usuario)).thenReturn(usuario);
        CadastroUsuarioRequest req = pedido();
        req.setFoto(" ");

        usuarioService.atualizar(7L, req);

        assertNull(usuario.getFoto());
    }

    // ---------- excluir ----------

    @Test
    @DisplayName("excluir sem jornada: registra quem excluiu, solta os logs e apaga codigos e penas antes do apenado")
    void excluirSemJornada() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        Pena p1 = pena(10L);
        when(penaRepository.findByUsuario_IdUsuarioOrderByDataInicioDescIdPenaDesc(7L)).thenReturn(List.of(p1));

        usuarioService.excluir(7L, ADMIN);

        assertTrue(p1.getInstituicoesVinculadas().isEmpty());
        InOrder ordem = inOrder(eventoRepository, logAcessoRepository, codigoAcessoRepository, penaRepository, usuarioRepository);
        ordem.verify(eventoRepository).save(argThat(e -> e.getAcao() == AcaoAdministrativa.APENADO_EXCLUIDO
                && e.getAdminNome().equals("Delegada") && e.getIdUsuario() == 7L && e.getDetalhes().contains("Pena 10")));
        ordem.verify(logAcessoRepository).desvincularDoUsuario(7L);
        ordem.verify(codigoAcessoRepository).deleteByUsuario_IdUsuario(7L);
        ordem.verify(penaRepository).delete(p1);
        ordem.verify(usuarioRepository).delete(usuario);
    }

    @Test
    @DisplayName("excluir: com jornada responde APENADO_COM_JORNADA (409) e nao apaga nada")
    void excluirComJornada() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(registroRepository.existsByPena_Usuario_IdUsuario(7L)).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class, () -> usuarioService.excluir(7L, ADMIN));

        assertEquals("APENADO_COM_JORNADA", ex.getCode());
        verifyNoInteractions(logAcessoRepository, codigoAcessoRepository, penaRepository, eventoRepository);
    }

    @Test
    @DisplayName("excluir: apenado inexistente responde USUARIO_NOT_FOUND e nao apaga nada")
    void excluirInexistente() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> usuarioService.excluir(7L, ADMIN));

        assertEquals("USUARIO_NOT_FOUND", ex.getCode());
        verifyNoInteractions(logAcessoRepository, codigoAcessoRepository, penaRepository, registroRepository);
    }

    // ---------- apoio ----------

    private static CadastroUsuarioRequest pedido() {
        CadastroUsuarioRequest req = new CadastroUsuarioRequest();
        req.setNome("Joao Souza");
        req.setCpf("12345678909");
        req.setCodigo("2b");
        req.setDataNascimento(java.time.LocalDate.of(1990, 1, 1));
        req.setEndereco("Rua A, 1");
        req.setBairro("Centro");
        req.setCidade("Sorocaba");
        req.setCep("18000000");
        req.setUf("SP");
        req.setNacionalidade("Portuguesa");
        req.setObservacao("obs");
        req.setTelefone("15999999999");
        req.setFoto("foto-nova");
        req.setAdminId(1L);
        return req;
    }

    private static void assertCamposDoPedido(Usuario u) {
        assertCamposDoPedido(u, "15999999999");
    }

    private static void assertCamposDoPedido(Usuario u, String telefone) {
        assertEquals("Joao Souza", u.getNome());
        assertEquals("12345678909", u.getCpf());
        assertEquals("2b", u.getCodigo());
        assertEquals(java.time.LocalDate.of(1990, 1, 1), u.getDataNascimento());
        assertEquals("Rua A, 1", u.getEndereco());
        assertEquals("Centro", u.getBairro());
        assertEquals("Sorocaba", u.getCidade());
        assertEquals("18000000", u.getCep());
        assertEquals("SP", u.getUf());
        assertEquals("obs", u.getObservacao());
        if (telefone == null) {
            assertNull(u.getTelefone());
        } else {
            assertEquals(telefone, u.getTelefone());
        }
    }

    private static Pena pena(long id) {
        Pena p = new Pena();
        p.setIdPena(id);
        p.setInstituicoesVinculadas(new ArrayList<>(List.of(new Instituicao())));
        return p;
    }

    // ---------- evento do que o administrador fez (B19) ----------

    /** Pedido que repete o que ja esta gravado em {@code usuario}. */
    private static CadastroUsuarioRequest pedidoIgualAoGravado() {
        CadastroUsuarioRequest req = new CadastroUsuarioRequest();
        req.setNome("Carlos Silva");
        req.setCpf("529.982.247-25");
        req.setCodigo("1a");
        return req;
    }

    private String detalhesDaEdicao(CadastroUsuarioRequest req) {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.saveAndFlush(usuario)).thenReturn(usuario);
        usuarioService.atualizar(7L, req);
        org.mockito.ArgumentCaptor<String> detalhes = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(eventos).registrar(org.mockito.ArgumentMatchers.eq(AcaoAdministrativa.APENADO_EDITADO),
                org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.isNull(), detalhes.capture());
        return detalhes.getValue();
    }

    @Test
    @DisplayName("evento: CPF trocado por outro de mesmo final fica registrado, sem o numero inteiro")
    void eventoCpfDeMesmoFinal() {
        CadastroUsuarioRequest req = pedidoIgualAoGravado();
        req.setCpf("11122233325");

        assertEquals("Apenado Carlos Silva: cpf ****25 -> ****25", detalhesDaEdicao(req));
    }

    @Test
    @DisplayName("evento: salvar sem mudar nada nao grava edicao")
    void eventoSemMudanca() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.saveAndFlush(usuario)).thenReturn(usuario);

        usuarioService.atualizar(7L, pedidoIgualAoGravado());

        verifyNoInteractions(eventos);
    }

    @Test
    @DisplayName("evento: campo preenchido e campo esvaziado aparecem com -")
    void eventoCampoPreenchidoEEsvaziado() {
        usuario.setTelefone("15999999999");
        CadastroUsuarioRequest req = pedidoIgualAoGravado();
        req.setBairro("Centro");

        assertEquals("Apenado Carlos Silva: bairro - -> Centro; telefone 15999999999 -> -", detalhesDaEdicao(req));
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0} -> {1}: {2}")
    @org.junit.jupiter.params.provider.CsvSource({
            "antiga, nova, foto trocada",
            "antiga, ' ',  foto removida",
            ",       nova, foto incluida"
    })
    @DisplayName("evento: a foto aparece so como trocada, removida ou incluida")
    void eventoFoto(String antes, String depois, String esperado) {
        usuario.setFoto(antes);
        CadastroUsuarioRequest req = pedidoIgualAoGravado();
        req.setFoto(depois);

        assertEquals("Apenado Carlos Silva: " + esperado, detalhesDaEdicao(req));
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "foto [{0}]: {1}")
    @org.junit.jupiter.params.provider.CsvSource({"f, com foto", "' ', sem foto", ", sem foto"})
    @DisplayName("evento: o cadastro diz se entrou com foto, e foto em branco nao e gravada")
    void eventoCadastro(String foto, String esperado) {
        when(administradorRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
        CadastroUsuarioRequest req = pedido();
        req.setFoto(foto);

        usuarioService.cadastrar(req);

        verify(eventos).registrar(AcaoAdministrativa.APENADO_CADASTRADO, null, null,
                "Apenado Joao Souza (codigo 2b) cadastrado " + esperado);
    }
}
