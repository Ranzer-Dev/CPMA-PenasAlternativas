package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.api.dto.CadastroPenaRequest;
import br.gov.sp.cpma.api.dto.EstimativaPenaRequest;
import br.gov.sp.cpma.api.dto.EstimativaPenaResponse;
import br.gov.sp.cpma.api.dto.PenaResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.entity.AcaoAdministrativa;
import br.gov.sp.cpma.domain.entity.EventoAdministrativo;
import br.gov.sp.cpma.domain.entity.Instituicao;
import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.EventoAdministrativoRepository;
import br.gov.sp.cpma.domain.repository.InstituicaoRepository;
import br.gov.sp.cpma.domain.repository.PenaRepository;
import br.gov.sp.cpma.domain.repository.RegistroDeTrabalhoRepository;
import br.gov.sp.cpma.domain.repository.UsuarioRepository;
import br.gov.sp.cpma.domain.util.CalculadoraExecucaoPenal;
import br.gov.sp.cpma.domain.util.CodigoPenaCalculator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
public class PenaService {

    private final PenaRepository penaRepository;
    private final UsuarioRepository usuarioRepository;
    private final InstituicaoRepository instituicaoRepository;
    private final RegistroDeTrabalhoRepository registroRepository;
    private final EventoAdministrativoRepository eventoRepository;

    public PenaService(PenaRepository penaRepository,
                       UsuarioRepository usuarioRepository,
                       InstituicaoRepository instituicaoRepository,
                       RegistroDeTrabalhoRepository registroRepository,
                       EventoAdministrativoRepository eventoRepository) {
        this.penaRepository = penaRepository;
        this.usuarioRepository = usuarioRepository;
        this.instituicaoRepository = instituicaoRepository;
        this.registroRepository = registroRepository;
        this.eventoRepository = eventoRepository;
    }

    @Transactional
    public PenaResponse cadastrar(CadastroPenaRequest req) {
        Usuario usuario = usuarioRepository.findByIdWithLock(req.getUsuarioId())
                .orElseThrow(() -> new DomainException("USUARIO_NOT_FOUND", "Apenado nao encontrado", HttpStatus.NOT_FOUND));

        // Depois da trava: um reenvio simultaneo so chega aqui quando o primeiro ja gravou.
        Optional<Pena> jaCadastrada = Optional.ofNullable(req.getChaveIdempotencia()).flatMap(penaRepository::findByChaveIdempotencia);
        if (jaCadastrada.isPresent()) {
            return respostaDoReenvio(jaCadastrada.get(), req);
        }

        Instituicao instPrincipal = instituicaoRepository.findById(req.getInstituicaoId())
                .orElseThrow(() -> new DomainException("INSTITUICAO_NOT_FOUND", "Instituicao principal nao encontrada", HttpStatus.NOT_FOUND));

        int totalPenasAtuais = penaRepository.countByUsuario_IdUsuario(usuario.getIdUsuario());
        String novoCodigo = CodigoPenaCalculator.calcularProximoCodigo(totalPenasAtuais);

        Pena pena = new Pena();
        pena.setChaveIdempotencia(req.getChaveIdempotencia());
        pena.setUsuario(usuario);
        pena.setInstituicaoPrincipal(instPrincipal);
        pena.setTipoPena(req.getTipoPena());
        pena.setDataInicio(req.getDataInicio());
        pena.setDescricao(req.getDescricao());
        pena.setDiasSemanaEHorariosDisponivel(req.getDiasSemanaEHorariosDisponivel());
        pena.setAtividadesAcordadas(req.getAtividadesAcordadas());
        pena.setHorasSemanais(req.getHorasSemanais());
        pena.setHorasTotais(req.getHorasTotais());
        recalcularPrazo(pena, req.getDataTermino());
        vincularOutras(pena, req.getOutrasInstituicoesIds());

        Pena salva = penaRepository.save(pena);

        usuario.setCodigo(novoCodigo);
        usuarioRepository.save(usuario);

        return new PenaResponse(salva);
    }

    /** O mesmo pedido recebe a pena ja criada; dados diferentes sao recusados, para nao parecer que foram salvos. */
    private static PenaResponse respostaDoReenvio(Pena pena, CadastroPenaRequest req) {
        if (!mesmosDados(pena, req)) {
            throw new DomainException("PENA_JA_CADASTRADA",
                    "Esta pena ja foi cadastrada em um envio anterior, com outros dados. Edite a pena existente na lista.",
                    HttpStatus.CONFLICT);
        }
        return new PenaResponse(pena);
    }

    /** Termino e outras instituicoes sao opcionais: sem eles no pedido, vale o que o servidor gravou. */
    private static boolean mesmosDados(Pena pena, CadastroPenaRequest req) {
        PenaResponse gravada = new PenaResponse(pena);
        return Objects.equals(gravada.getUsuarioId(), req.getUsuarioId())
                && Objects.equals(gravada.getInstituicaoPrincipalId(), req.getInstituicaoId())
                && Objects.equals(gravada.getTipoPena(), req.getTipoPena())
                && Objects.equals(gravada.getDataInicio(), req.getDataInicio())
                && (req.getDataTermino() == null || req.getDataTermino().equals(gravada.getDataTermino()))
                && Objects.equals(gravada.getDescricao(), req.getDescricao())
                && Objects.equals(gravada.getDiasSemanaEHorariosDisponivel(), req.getDiasSemanaEHorariosDisponivel())
                && Objects.equals(gravada.getAtividadesAcordadas(), req.getAtividadesAcordadas())
                && Objects.equals(gravada.getHorasSemanais(), req.getHorasSemanais())
                && Objects.equals(gravada.getHorasTotais(), req.getHorasTotais())
                && (req.getOutrasInstituicoesIds() == null
                    || Set.copyOf(req.getOutrasInstituicoesIds()).equals(Set.copyOf(gravada.getInstituicoesVinculadasIds())));
    }

    @Transactional(readOnly = true)
    public List<PenaResponse> listarPorUsuario(Long usuarioId) {
        if (!usuarioRepository.existsById(usuarioId)) {
            throw new DomainException("USUARIO_NOT_FOUND", "Apenado nao encontrado", HttpStatus.NOT_FOUND);
        }
        return penaRepository.findByUsuario_IdUsuarioOrderByDataInicioDescIdPenaDesc(usuarioId)
                .stream()
                .map(PenaResponse::new)
                .toList();
    }

    @Transactional(readOnly = true)
    public PenaResponse buscarPorId(Long idPena) {
        Pena p = penaRepository.findById(idPena)
                .orElseThrow(() -> new DomainException("PENA_NOT_FOUND", "Pena nao encontrada", HttpStatus.NOT_FOUND));
        return new PenaResponse(p);
    }

    @Transactional
    public PenaResponse atualizar(Long idPena, CadastroPenaRequest req) {
        Pena pena = penaRepository.findById(idPena)
                .orElseThrow(() -> new DomainException("PENA_NOT_FOUND", "Pena nao encontrada", HttpStatus.NOT_FOUND));
        if (req.getInstituicaoId() != null) {
            pena.setInstituicaoPrincipal(instituicaoRepository.findById(req.getInstituicaoId())
                    .orElseThrow(() -> new DomainException("INSTITUICAO_NOT_FOUND", "Instituicao principal nao encontrada", HttpStatus.NOT_FOUND)));
        }
        mesclarDados(pena, req);
        recalcularPrazo(pena, req.getDataTermino());
        vincularOutras(pena, req.getOutrasInstituicoesIds());
        return new PenaResponse(penaRepository.save(pena));
    }

    /** Aplica os campos informados no pedido; campo nulo (ou tipo em branco) mantem o valor atual. */
    private static void mesclarDados(Pena pena, CadastroPenaRequest req) {
        if (req.getTipoPena() != null && !req.getTipoPena().isBlank()) {
            pena.setTipoPena(req.getTipoPena());
        }
        Optional.ofNullable(req.getDataInicio()).ifPresent(pena::setDataInicio);
        Optional.ofNullable(req.getHorasSemanais()).ifPresent(pena::setHorasSemanais);
        Optional.ofNullable(req.getHorasTotais()).ifPresent(pena::setHorasTotais);
        Optional.ofNullable(req.getDescricao()).ifPresent(pena::setDescricao);
        Optional.ofNullable(req.getDiasSemanaEHorariosDisponivel()).ifPresent(pena::setDiasSemanaEHorariosDisponivel);
        Optional.ofNullable(req.getAtividadesAcordadas()).ifPresent(pena::setAtividadesAcordadas);
    }

    /**
     * Tempo estimado em meses e data de termino. O termino informado vale; sem ele, e estimado a partir
     * do inicio e das horas; sem inicio, fica vazio.
     */
    private static void recalcularPrazo(Pena pena, LocalDate terminoInformado) {
        pena.setTempoPena(CalculadoraExecucaoPenal.estimarMeses(pena.getHorasTotais(), pena.getHorasSemanais()));
        LocalDate termino = terminoInformado;
        if (termino == null && pena.getDataInicio() != null) {
            termino = CalculadoraExecucaoPenal.calcularDataTerminoEstimada(
                    pena.getDataInicio(), pena.getHorasTotais(), pena.getHorasSemanais());
        }
        pena.setDataTermino(termino);
    }

    /** Lista nula mantem os vinculos; lista informada (mesmo vazia) os substitui. */
    private void vincularOutras(Pena pena, List<Long> idsInstituicoes) {
        if (idsInstituicoes != null) {
            pena.setInstituicoesVinculadas(new ArrayList<>(instituicaoRepository.findAllById(idsInstituicoes)));
        }
    }

    /** So exclui pena sem jornada: com horas lancadas, ela e a prova do que foi cumprido. */
    @Transactional
    public void excluir(Long idPena, AdminAutenticado admin) {
        Pena pena = penaRepository.findById(idPena)
                .orElseThrow(() -> new DomainException("PENA_NOT_FOUND", "Pena nao encontrada", HttpStatus.NOT_FOUND));
        if (registroRepository.existsByPena_IdPena(idPena)) {
            throw new DomainException("PENA_COM_JORNADA",
                    "Esta pena tem registros de trabalho e nao pode ser excluida. Se algum foi lancado errado, exclua o registro na ficha do apenado.",
                    HttpStatus.CONFLICT);
        }
        Usuario usuario = pena.getUsuario();
        eventoRepository.save(new EventoAdministrativo(Instant.now(), AcaoAdministrativa.PENA_EXCLUIDA, admin.id(), admin.nome(),
                usuario != null ? usuario.getIdUsuario() : null, idPena, descricao(pena)));
        pena.getInstituicoesVinculadas().clear();
        penaRepository.delete(pena);
    }

    static String descricao(Pena pena) {
        Usuario usuario = pena.getUsuario();
        Instituicao instituicao = pena.getInstituicaoPrincipal();
        return "Pena " + pena.getIdPena() + " de " + (usuario != null ? usuario.getNome() : "-") + ": " + pena.getTipoPena()
                + ", inicio " + pena.getDataInicio() + ", " + pena.getHorasTotais() + "h no total, " + pena.getHorasSemanais()
                + "h por semana, instituicao " + (instituicao != null ? instituicao.getNome() : "-");
    }

    @Transactional(readOnly = true)
    public List<PenaResponse> listarTodas() {
        return penaRepository.findAll()
                .stream()
                .map(PenaResponse::new)
                .toList();
    }

    public EstimativaPenaResponse calcularEstimativa(EstimativaPenaRequest req) {
        double meses = CalculadoraExecucaoPenal.estimarMeses(req.horasTotais(), req.horasSemanais());
        LocalDate termino = CalculadoraExecucaoPenal
                .calcularDataTerminoEstimada(req.dataInicio(), req.horasTotais(), req.horasSemanais());
        return new EstimativaPenaResponse(meses, termino);
    }
}
