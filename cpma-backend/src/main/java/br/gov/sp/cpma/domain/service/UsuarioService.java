package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.api.dto.CadastroUsuarioRequest;
import br.gov.sp.cpma.api.dto.UsuarioListaResponse;
import br.gov.sp.cpma.api.dto.UsuarioResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.entity.AcaoAdministrativa;
import br.gov.sp.cpma.domain.entity.Administrador;
import br.gov.sp.cpma.domain.entity.EventoAdministrativo;
import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.*;
import br.gov.sp.cpma.domain.util.Cpf;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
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
    private final RegistroDeEventos eventos;

    public UsuarioService(UsuarioRepository usuarioRepository,
                          AdministradorRepository administradorRepository,
                          PenaRepository penaRepository,
                          RegistroDeTrabalhoRepository registroRepository,
                          CodigoAcessoApenadoRepository codigoAcessoRepository,
                          LogAcessoApenadoRepository logAcessoRepository,
                          EventoAdministrativoRepository eventoRepository,
                          RegistroDeEventos eventos) {
        this.eventos = eventos;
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
        if (usuarioRepository.existsByCpf(Cpf.soDigitos(request.getCpf()))) {
            throw new DomainException("CPF_ALREADY_EXISTS", "Ja existe um apenado cadastrado com este CPF.", HttpStatus.CONFLICT);
        }

        // o responsavel e quem esta logado; o adminId do corpo so vale fora de uma rota do painel (B19)
        Long idAdmin = eventos.adminDaRequisicao().map(AdminAutenticado::id).orElse(request.getAdminId());
        Administrador admin = administradorRepository.findById(idAdmin)
                .orElseThrow(() -> new DomainException("ADMIN_NOT_FOUND", "Administrador responsavel nao foi encontrado.", HttpStatus.NOT_FOUND));

        Usuario usuario = new Usuario();
        copiarDados(usuario, request);
        usuario.setNacionalidade(request.getNacionalidade());
        usuario.setFoto(request.getFoto() == null || request.getFoto().isBlank() ? null : request.getFoto());
        usuario.setAdministrador(admin);
        Usuario salvo = usuarioRepository.save(usuario);
        eventos.registrar(AcaoAdministrativa.APENADO_CADASTRADO, salvo.getIdUsuario(), null,
                "Apenado " + salvo.getNome() + " (codigo " + salvo.getCodigo() + ") cadastrado " + (salvo.getFoto() != null ? "com foto" : "sem foto"));
        return new UsuarioResponse(salvo);
    }

    public static final String EDICAO_DESATUALIZADA = "Este apenado foi alterado depois que o formulario foi aberto, por outra pessoa "
            + "ou por um cadastro de pena. Abra o cadastro de novo para ver os dados atuais e refaca a alteracao.";

    /** A versao do pedido tem de ser a gravada: se outra gravacao veio antes, salvar desfaria essa gravacao (B59). */
    @Transactional
    public UsuarioResponse atualizar(Long id, CadastroUsuarioRequest request) {
        Usuario usuario = buscar(id);
        if (!Objects.equals(request.getVersao(), usuario.getVersao())) {
            throw new DomainException("EDICAO_DESATUALIZADA", EDICAO_DESATUALIZADA, HttpStatus.CONFLICT);
        }
        recusarCpfDeOutro(usuario, Cpf.soDigitos(request.getCpf()));
        Map<String, Object> antes = camposDoEvento(usuario);
        String fotoAntes = usuario.getFoto();
        copiarDados(usuario, request);
        if (request.getNacionalidade() != null) {
            usuario.setNacionalidade(request.getNacionalidade());
        }
        if (request.getFoto() != null) {
            // nula mantem; vazia e o "Remover" do painel e tira a foto, que sai da identificacao (B20)
            usuario.setFoto(request.getFoto().isBlank() ? null : request.getFoto());
        }
        // flush: a versao so sobe ao gravar, e a resposta precisa trazer a nova para o proximo salvar
        Usuario salvo = usuarioRepository.saveAndFlush(usuario);
        String mudancas = mudancas(antes, camposDoEvento(salvo), fotoAntes, salvo.getFoto());
        if (!mudancas.isEmpty()) {
            eventos.registrar(AcaoAdministrativa.APENADO_EDITADO, salvo.getIdUsuario(), null, "Apenado " + salvo.getNome() + ": " + mudancas);
        }
        return new UsuarioResponse(salvo);
    }

    /** Campos cuja troca fica no evento. O CPF vem inteiro para a comparacao; quem escreve o evento o mascara. */
    private static Map<String, Object> camposDoEvento(Usuario u) {
        Map<String, Object> campos = new LinkedHashMap<>();
        campos.put("nome", u.getNome());
        campos.put("cpf", u.getCpf());
        campos.put("codigo", u.getCodigo());
        campos.put("nascimento", u.getDataNascimento());
        campos.put("endereco", u.getEndereco());
        campos.put("bairro", u.getBairro());
        campos.put("cidade", u.getCidade());
        campos.put("cep", u.getCep());
        campos.put("uf", u.getUf());
        campos.put("telefone", u.getTelefone());
        campos.put("nacionalidade", u.getNacionalidade());
        campos.put("observacao", u.getObservacao());
        return campos;
    }

    private static String mudancas(Map<String, Object> antes, Map<String, Object> depois, String fotoAntes, String fotoDepois) {
        List<String> partes = new ArrayList<>();
        antes.forEach((campo, valor) -> {
            if (!Objects.equals(valor, depois.get(campo))) {
                partes.add(campo + " " + paraOEvento(campo, valor) + " -> " + paraOEvento(campo, depois.get(campo)));
            }
        });
        if (!Objects.equals(fotoAntes, fotoDepois)) {
            partes.add(fotoDepois == null ? "foto removida" : fotoAntes == null ? "foto incluida" : "foto trocada");
        }
        return String.join("; ", partes);
    }

    /** Do CPF, so os dois ultimos digitos vao para o evento. */
    private static String paraOEvento(String campo, Object valor) {
        if (valor == null) {
            return "-";
        }
        return campo.equals("cpf") ? valor.toString().replaceFirst(".*(?=..$)", "****") : valor.toString();
    }

    /** Na troca de CPF, o novo nao pode ser de outro apenado. */
    private void recusarCpfDeOutro(Usuario usuario, String cpf) {
        if (!usuario.getCpf().equals(cpf) && usuarioRepository.existsByCpf(cpf)) {
            throw new DomainException("CPF_ALREADY_EXISTS", "Ja existe outro apenado cadastrado com este CPF.", HttpStatus.CONFLICT);
        }
    }

    /** Campos que cadastro e atualizacao copiam do pedido como vierem (inclusive nulos); do CPF, so os numeros. */
    private static void copiarDados(Usuario usuario, CadastroUsuarioRequest request) {
        usuario.setNome(request.getNome());
        usuario.setCpf(Cpf.soDigitos(request.getCpf()));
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
                .orElseThrow(() -> new DomainException("USUARIO_NOT_FOUND", "Apenado nao encontrado com o ID fornecido: " + id, HttpStatus.NOT_FOUND));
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
    public List<UsuarioListaResponse> listarTodos() {
        return usuarioRepository.listarSemFoto();
    }

    @Transactional(readOnly = true)
    public UsuarioResponse buscarPorId(Long id) {
        return new UsuarioResponse(buscar(id));
    }
}
