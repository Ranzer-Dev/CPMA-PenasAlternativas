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
        verify(usuarioRepository, never()).existsByCodigo(anyString());
    }

    @Test
    @DisplayName("cadastrar: codigo repetido responde CODIGO_ALREADY_EXISTS (409)")
    void cadastrarCodigoRepetido() {
        when(usuarioRepository.existsByCodigo("2b")).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class, () -> usuarioService.cadastrar(pedido()));

        assertEquals("CODIGO_ALREADY_EXISTS", ex.getCode());
        assertEquals("Ja existe um apenado cadastrado com este codigo.", ex.getMessage());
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
    @DisplayName("atualizar: apenado inexistente responde USER_NOT_FOUND com o id na mensagem")
    void atualizarInexistente() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> usuarioService.atualizar(7L, pedido()));

        assertEquals("USER_NOT_FOUND", ex.getCode());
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
    @DisplayName("atualizar: codigo trocado para um ja usado responde CODIGO_ALREADY_EXISTS")
    void atualizarCodigoDeOutro() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.existsByCodigo("2b")).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class, () -> usuarioService.atualizar(7L, pedido()));

        assertEquals("CODIGO_ALREADY_EXISTS", ex.getCode());
        assertEquals("Ja existe outro apenado cadastrado com este codigo.", ex.getMessage());
    }

    @Test
    @DisplayName("atualizar: CPF e codigo iguais aos atuais nao consultam duplicidade")
    void atualizarSemTrocarCpfECodigo() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.save(usuario)).thenReturn(usuario);
        CadastroUsuarioRequest req = pedido();
        req.setCpf("52998224725");
        req.setCodigo("1a");

        usuarioService.atualizar(7L, req);

        verify(usuarioRepository, never()).existsByCpf(anyString());
        verify(usuarioRepository, never()).existsByCodigo(anyString());
    }

    @Test
    @DisplayName("atualizar: sobrescreve os campos (ate com nulo), mas mantem nacionalidade nula, foto em branco e administrador")
    void atualizarSobrescreveCampos() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(usuario));
        when(usuarioRepository.save(usuario)).thenReturn(usuario);
        CadastroUsuarioRequest req = pedido();
        req.setNacionalidade(null);
        req.setFoto("  ");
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
        when(usuarioRepository.save(usuario)).thenReturn(usuario);

        usuarioService.atualizar(7L, pedido());

        assertEquals("Portuguesa", usuario.getNacionalidade());
        assertEquals("foto-nova", usuario.getFoto());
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
    @DisplayName("excluir: apenado inexistente responde USER_NOT_FOUND e nao apaga nada")
    void excluirInexistente() {
        when(usuarioRepository.findById(7L)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> usuarioService.excluir(7L, ADMIN));

        assertEquals("USER_NOT_FOUND", ex.getCode());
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
}
