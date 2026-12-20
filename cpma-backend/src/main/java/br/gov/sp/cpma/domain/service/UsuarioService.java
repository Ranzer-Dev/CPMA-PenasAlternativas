package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.api.dto.CadastroUsuarioRequest;
import br.gov.sp.cpma.api.dto.UsuarioResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.entity.AcaoAdministrativa;
import br.gov.sp.cpma.domain.entity.Administrador;
import br.gov.sp.cpma.domain.entity.EventoAdministrativo;
import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class UsuarioService {

    private final UsuarioRepository usuarioRepository;
    private final AdministradorRepository administradorRepository;
    private final PenaRepository penaRepository;
    private final RegistroDeTrabalhoRepository registroRepository;
    private final CodigoAcessoApenadoRepository codigoAcessoRepository;
    private final LogAcessoApenadoRepository logAcessoRepository;
    private final EventoAdministrativoRepository eventoRepository;

    public UsuarioService(UsuarioRepository usuarioRepository,
                          AdministradorRepository administradorRepository,
                          PenaRepository penaRepository,
                          RegistroDeTrabalhoRepository registroRepository,
                          CodigoAcessoApenadoRepository codigoAcessoRepository,
                          LogAcessoApenadoRepository logAcessoRepository,
                          EventoAdministrativoRepository eventoRepository) {
        this.usuarioRepository = usuarioRepository;
        this.administradorRepository = administradorRepository;
        this.penaRepository = penaRepository;
        this.registroRepository = registroRepository;
        this.codigoAcessoRepository = codigoAcessoRepository;
        this.logAcessoRepository = logAcessoRepository;
        this.eventoRepository = eventoRepository;
    }

    @Transactional
    public UsuarioResponse cadastrar(CadastroUsuarioRequest request) {
        if (usuarioRepository.existsByCpf(request.getCpf())) {
            throw new DomainException("CPF_ALREADY_EXISTS", "Ja existe um apenado cadastrado com este CPF.", HttpStatus.CONFLICT);
        }

        if (usuarioRepository.existsByCodigo(request.getCodigo())) {
            throw new DomainException("CODIGO_ALREADY_EXISTS", "Ja existe um apenado cadastrado com este codigo.", HttpStatus.CONFLICT);
        }

        Administrador admin = administradorRepository.findById(request.getAdminId())
                .orElseThrow(() -> new DomainException("ADMIN_NOT_FOUND", "Administrador responsavel nao foi encontrado.", HttpStatus.NOT_FOUND));

        Usuario usuario = new Usuario();
        copiarDados(usuario, request);
        usuario.setNacionalidade(request.getNacionalidade());
        usuario.setFoto(request.getFoto());
        usuario.setAdministrador(admin);
        return new UsuarioResponse(usuarioRepository.save(usuario));
    }

    @Transactional
    public UsuarioResponse atualizar(Long id, CadastroUsuarioRequest request) {
        Usuario usuario = buscar(id);
        recusarCpfOuCodigoDeOutro(usuario, request);
        copiarDados(usuario, request);
        if (request.getNacionalidade() != null) {
            usuario.setNacionalidade(request.getNacionalidade());
        }
        if (request.getFoto() != null && !request.getFoto().isBlank()) {
            usuario.setFoto(request.getFoto());
        }
        return new UsuarioResponse(usuarioRepository.save(usuario));
    }

    /** Na troca de CPF ou de codigo, o novo valor nao pode ser de outro apenado. */
    private void recusarCpfOuCodigoDeOutro(Usuario usuario, CadastroUsuarioRequest request) {
        if (!usuario.getCpf().equals(request.getCpf()) && usuarioRepository.existsByCpf(request.getCpf())) {
            throw new DomainException("CPF_ALREADY_EXISTS", "Ja existe outro apenado cadastrado com este CPF.", HttpStatus.CONFLICT);
        }
        if (!usuario.getCodigo().equals(request.getCodigo()) && usuarioRepository.existsByCodigo(request.getCodigo())) {
            throw new DomainException("CODIGO_ALREADY_EXISTS", "Ja existe outro apenado cadastrado com este codigo.", HttpStatus.CONFLICT);
        }
    }

    /** Campos que cadastro e atualizacao copiam do pedido como vierem (inclusive nulos). */
    private static void copiarDados(Usuario usuario, CadastroUsuarioRequest request) {
        usuario.setNome(request.getNome());
        usuario.setCpf(request.getCpf());
        usuario.setCodigo(request.getCodigo());
        usuario.setDataNascimento(request.getDataNascimento());
        usuario.setEndereco(request.getEndereco());
        usuario.setBairro(request.getBairro());
        usuario.setCidade(request.getCidade());
        usuario.setCep(request.getCep());
        usuario.setUf(request.getUf());
        usuario.setObservacao(request.getObservacao());
        usuario.setTelefone(request.getTelefone());
    }

    private Usuario buscar(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new DomainException("USER_NOT_FOUND", "Apenado nao encontrado com o ID fornecido: " + id, HttpStatus.NOT_FOUND));
    }

    /** So exclui quem nao tem jornada. Os registros de acesso ficam na auditoria, sem o vinculo. */
    @Transactional
    public void excluir(Long id, AdminAutenticado admin) {
        Usuario usuario = buscar(id);
        if (registroRepository.existsByPena_Usuario_IdUsuario(id)) {
            throw new DomainException("APENADO_COM_JORNADA",
                    "Este apenado tem registros de trabalho e nao pode ser excluido: eles sao a prova das horas cumpridas.",
                    HttpStatus.CONFLICT);
        }
        List<Pena> penas = penaRepository.findByUsuario_IdUsuarioOrderByDataInicioDescIdPenaDesc(id);
        eventoRepository.save(new EventoAdministrativo(Instant.now(), AcaoAdministrativa.APENADO_EXCLUIDO, admin.id(), admin.nome(), id, null,
                "Apenado " + id + ": " + usuario.getNome() + ", codigo " + usuario.getCodigo()
                        + penas.stream().map(p -> "; " + PenaService.descricao(p)).collect(Collectors.joining())));

        logAcessoRepository.desvincularDoUsuario(id);
        codigoAcessoRepository.deleteByUsuario_IdUsuario(id);
        for (Pena pena : penas) {
            pena.getInstituicoesVinculadas().clear();
            penaRepository.delete(pena);
        }
        usuarioRepository.delete(usuario);
    }

    @Transactional(readOnly = true)
    public List<UsuarioResponse> listarTodos() {
        return usuarioRepository.findAll().stream()
                .map(UsuarioResponse::new)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public UsuarioResponse buscarPorId(Long id) {
        return new UsuarioResponse(buscar(id));
    }
}
