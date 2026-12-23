package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.domain.entity.AcaoAdministrativa;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.api.dto.*;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.entity.Administrador;
import br.gov.sp.cpma.domain.entity.CodigoAcessoApenado;
import br.gov.sp.cpma.domain.entity.MetodoAcesso;
import br.gov.sp.cpma.domain.entity.StatusCodigoAcesso;
import br.gov.sp.cpma.domain.entity.LogAcessoApenado;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.AdministradorRepository;
import br.gov.sp.cpma.domain.repository.CodigoAcessoApenadoRepository;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import br.gov.sp.cpma.domain.repository.UsuarioRepository;
import br.gov.sp.cpma.domain.util.LimiteDeTentativas;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class TotemService {

    /** Semelhanca minima entre o rosto e a foto cadastrada. Nunca vem do pedido: quem pede escolheria 0,01. */
    private static final double LIMIAR_TOTEM = 0.6;
    private static final double LIMIAR_IDENTIFICACAO = 0.7;
    private static final String CODIGO_DO_TOTEM = "codigo";

    private final LimiteDeTentativas limite = new LimiteDeTentativas(10, Duration.ofMinutes(5), Clock.systemUTC());
    private final TokenService tokenService;
    private final BiometriaClientService biometriaClientService;
    private final AdministradorRepository administradorRepository;
    private final UsuarioRepository usuarioRepository;
    private final CodigoAcessoApenadoRepository codigoAcessoRepository;
    private final LogAcessoApenadoRepository logAcessoRepository;
    private final SecureRandom random = new SecureRandom();
    /** Uma identificacao 1:N por vez; a mais nova faz a anterior desistir (B12). */
    private final ReentrantLock umaIdentificacaoPorVez = new ReentrantLock();
    private final AtomicLong ultimaIdentificacao = new AtomicLong();

    private final RegistroDeEventos eventos;

    public TotemService(
            TokenService tokenService,
            BiometriaClientService biometriaClientService,
            AdministradorRepository administradorRepository,
            UsuarioRepository usuarioRepository,
            CodigoAcessoApenadoRepository codigoAcessoRepository,
            LogAcessoApenadoRepository logAcessoRepository,
            RegistroDeEventos eventos) {
        this.eventos = eventos;
        this.tokenService = tokenService;
        this.biometriaClientService = biometriaClientService;
        this.administradorRepository = administradorRepository;
        this.usuarioRepository = usuarioRepository;
        this.codigoAcessoRepository = codigoAcessoRepository;
        this.logAcessoRepository = logAcessoRepository;
    }

    /**
     * Trava o apenado, para que pedidos simultaneos deixem um so codigo ATIVO; vence os codigos que passaram
     * da validade, cancela so o que esta ATIVO (um USADO de etapa 2 em curso fica como esta) e sorteia um
     * numero que nenhum codigo ATIVO tem (B13). Os indices da V7 garantem as duas coisas no banco.
     */
    @Transactional
    public CodigoAcessoResponse gerarCodigoAcesso(GerarCodigoAcessoRequest request) {
        Usuario usuario = usuarioRepository.findByIdWithLock(request.usuarioId())
                .orElseThrow(() -> new DomainException("USUARIO_NOT_FOUND", "Apenado nao encontrado.", HttpStatus.NOT_FOUND));

        // quem gera e quem esta logado; o adminId do corpo so vale fora de uma rota do painel (B19)
        Long idAdmin = eventos.adminDaRequisicao().map(AdminAutenticado::id).orElse(request.adminId());
        Administrador admin = administradorRepository.findById(idAdmin)
                .orElseThrow(() -> new DomainException("ADMIN_NOT_FOUND", "Administrador nao encontrado.", HttpStatus.NOT_FOUND));

        Instant now = Instant.now();
        codigoAcessoRepository.expirarVencidos(now, StatusCodigoAcesso.EXPIRADO, StatusCodigoAcesso.ATIVO);
        codigoAcessoRepository.cancelarAtivos(usuario.getIdUsuario(), StatusCodigoAcesso.CANCELADO, StatusCodigoAcesso.ATIVO);

        String codigo = sortearNumeroLivre();
        Instant expiracao = now.plus(Duration.ofMinutes(request.minutosValidade()));

        CodigoAcessoApenado novoCodigo = new CodigoAcessoApenado();
        novoCodigo.setUsuario(usuario);
        novoCodigo.setAdministrador(admin);
        novoCodigo.setCodigo(codigo);
        novoCodigo.setDataGeracao(now);
        novoCodigo.setDataExpiracao(expiracao);
        novoCodigo.setStatus(StatusCodigoAcesso.ATIVO);

        CodigoAcessoApenado salvo = codigoAcessoRepository.save(novoCodigo);
        // o numero do codigo nao vai para o evento: ele ainda vale
        eventos.registrar(AcaoAdministrativa.CODIGO_TOTEM_GERADO, usuario.getIdUsuario(), null,
                "Codigo de acesso do totem gerado para " + usuario.getNome() + ", valido por " + request.minutosValidade() + " minutos");

        return new CodigoAcessoResponse(
                salvo.getCodigo(),
                usuario.getIdUsuario(),
                usuario.getNome(),
                salvo.getDataGeracao(),
                salvo.getDataExpiracao(),
                salvo.getStatus().name()
        );
    }

    /**
     * Seis digitos que nenhum codigo ATIVO usa. Conferir antes de gravar evita o erro do indice unico,
     * que no Postgres derruba a transacao inteira.
     */
    private String sortearNumeroLivre() {
        for (int tentativa = 0; tentativa < 50; tentativa++) {
            String codigo = String.format("%06d", random.nextInt(1000000));
            if (!codigoAcessoRepository.existsByCodigoAndStatus(codigo, StatusCodigoAcesso.ATIVO)) {
                return codigo;
            }
        }
        throw new DomainException("CODIGO_INDISPONIVEL", "Nao foi possivel gerar um codigo livre. Tente de novo.", HttpStatus.SERVICE_UNAVAILABLE);
    }

    /** A recusa nao desfaz a transacao: o registro da tentativa precisa ficar. */
    @Transactional(noRollbackFor = DomainException.class)
    public ValidarCodigoEtapa1Response validarCodigoEtapa1(ValidarCodigoEtapa1Request request) {
        limite.exigirLivre(CODIGO_DO_TOTEM);
        CodigoAcessoApenado codigoAcesso = codigoAcessoRepository
                .findByCodigoAndStatus(request.codigo(), StatusCodigoAcesso.ATIVO)
                .orElse(null);

        if (codigoAcesso == null || codigoAcesso.getDataExpiracao().isBefore(Instant.now())) {
            limite.registrarErro(CODIGO_DO_TOTEM);
            vencerSeExpirado(codigoAcesso);
            registrarFalha(MetodoAcesso.ETAPA1_CODIGO, codigoAcesso, request.codigo(),
                    codigoAcesso == null ? "Codigo nao encontrado ou inativo" : "Codigo expirado");

            throw new DomainException(
                    "INVALID_OR_EXPIRED_CODE",
                    "O codigo de acesso informado e invalido ou expirou.",
                    HttpStatus.BAD_REQUEST
            );
        }

        Usuario usuario = codigoAcesso.getUsuario();
        if (usuario.getFoto() == null || usuario.getFoto().isBlank()) {
            registrarFalha(MetodoAcesso.ETAPA1_CODIGO, codigoAcesso, request.codigo(), "Apenado sem foto cadastrada");
            throw new DomainException(
                    "USER_PHOTO_NOT_REGISTERED",
                    "O apenado titular do codigo (" + usuario.getNome() + ") nao possui foto cadastrada no sistema. Compareca ao balcao de atendimento.",
                    HttpStatus.BAD_REQUEST
            );
        }

        return new ValidarCodigoEtapa1Response(
                true,
                "Codigo validado com sucesso. Prossiga para a avaliacao biometrica facial.",
                usuario.getIdUsuario(),
                usuario.getNome(),
                usuario.getCodigo(),
                codigoAcesso.getCodigo(),
                true
        );
    }

    /**
     * Sem transacao: cada leitura e gravacao e curta, e nada fica preso enquanto o servico facial responde (B12).
     * O uso unico vem de {@link CodigoAcessoApenadoRepository#consumir}, que so gasta um codigo ainda ATIVO.
     */
    public ValidarAcessoResponse validarBiometriaEtapa2(ValidarBiometriaEtapa2Request request) {
        limite.exigirLivre(CODIGO_DO_TOTEM);
        CodigoAcessoApenado codigoAcesso = codigoAcessoRepository
                .findComApenado(request.codigo(), StatusCodigoAcesso.ATIVO)
                .orElse(null);

        if (codigoAcesso == null || codigoAcesso.getDataExpiracao().isBefore(Instant.now())) {
            limite.registrarErro(CODIGO_DO_TOTEM);
            vencerSeExpirado(codigoAcesso);
            registrarFalha(MetodoAcesso.ETAPA2_CODIGO, codigoAcesso, request.codigo(),
                    codigoAcesso == null ? "Codigo nao encontrado ou inativo na 2a etapa" : "Codigo expirado na 2a etapa");

            throw new DomainException(
                    "INVALID_OR_EXPIRED_CODE",
                    "O codigo de acesso informado e invalido ou expirou.",
                    HttpStatus.BAD_REQUEST
            );
        }

        Usuario usuario = codigoAcesso.getUsuario();
        if (usuario.getFoto() == null || usuario.getFoto().isBlank()) {
            registrarFalha(MetodoAcesso.ETAPA2_CODIGO, codigoAcesso, request.codigo(), "Apenado sem foto cadastrada");
            throw new DomainException(
                    "USER_PHOTO_NOT_REGISTERED",
                    "O apenado titular do codigo (" + usuario.getNome() + ") nao possui foto cadastrada no sistema.",
                    HttpStatus.BAD_REQUEST
            );
        }

        BiometriaClientService.BiometriaCompareResult result;
        try {
            result = biometriaClientService.compararFaces(request.fotoCapturadaBase64(), usuario.getFoto(), LIMIAR_TOTEM);
        } catch (DomainException e) {
            registrarFalha(MetodoAcesso.ETAPA2_FALHA_TECNICA, codigoAcesso, request.codigo(),
                    "Servico facial nao respondeu ou respondeu com erro (HTTP " + e.getStatus().value() + ")");
            throw e;
        }

        if (!result.isMatch()) {
            registrarFalha(MetodoAcesso.ETAPA2_BIOMETRIA, codigoAcesso, request.codigo(),
                    "Falha biometrica: rosto nao confere com titular " + usuario.getNome() + " (confianca: " + result.getConfidence() + ")");

            throw new DomainException(
                    "BIOMETRIA_MISMATCH",
                    "Reconhecimento facial nao corresponde ao apenado titular do codigo (" + usuario.getNome() + "). Tente novamente ou dirija-se ao balcao.",
                    HttpStatus.FORBIDDEN
            );
        }

        if (codigoAcessoRepository.consumir(codigoAcesso.getIdCodigoAcesso(), Instant.now(),
                StatusCodigoAcesso.USADO, StatusCodigoAcesso.ATIVO) == 0) {
            registrarFalha(MetodoAcesso.ETAPA2_CODIGO, codigoAcesso, request.codigo(),
                    "Codigo usado ou cancelado enquanto o rosto era conferido");
            throw new DomainException(
                    "INVALID_OR_EXPIRED_CODE",
                    "O codigo de acesso informado e invalido ou expirou.",
                    HttpStatus.BAD_REQUEST
            );
        }

        LogAcessoApenado logSucesso = new LogAcessoApenado();
        logSucesso.setUsuario(usuario);
        logSucesso.setCodigoAcesso(codigoAcesso);
        logSucesso.setMetodo(MetodoAcesso.ETAPA2_BIOMETRIA);
        logSucesso.setSucesso(true);
        logSucesso.setCodigoTentado(mascarar(request.codigo()));
        logSucesso.setMensagem("Acesso 2FA validado com sucesso (Codigo + Biometria 1:1, confianca: " + result.getConfidence() + ")");
        logAcessoRepository.save(logSucesso);

        String tokenSessao = tokenService.gerarTokenSessaoApenado(usuario.getIdUsuario(), usuario.getNome(), usuario.getCodigo());
        return new ValidarAcessoResponse(
                true,
                "Autenticacao em duas etapas concluida com sucesso!",
                usuario.getIdUsuario(),
                usuario.getNome(),
                usuario.getCodigo(),
                tokenSessao
        );
    }

    /** Codigo achado mas vencido deixa de ficar ATIVO; aproveita e vence os outros que passaram da hora (B13). */
    private void vencerSeExpirado(CodigoAcessoApenado codigoAcesso) {
        if (codigoAcesso != null) {
            codigoAcessoRepository.expirarVencidos(Instant.now(), StatusCodigoAcesso.EXPIRADO, StatusCodigoAcesso.ATIVO);
        }
    }

    private void registrarFalha(MetodoAcesso metodo, CodigoAcessoApenado codigoAcesso, String codigo, String mensagem) {
        LogAcessoApenado log = new LogAcessoApenado();
        log.setUsuario(codigoAcesso != null ? codigoAcesso.getUsuario() : null);
        log.setCodigoAcesso(codigoAcesso);
        log.setMetodo(metodo);
        log.setSucesso(false);
        log.setCodigoTentado(mascarar(codigo));
        log.setMensagem(mensagem);
        logAcessoRepository.save(log);
    }

    /** "738251" vira "****51": o codigo recusado pode ainda valer, ou ser o de outra pessoa com um digito trocado. */
    private static String mascarar(String codigo) {
        return "****" + (codigo.length() > 4 ? codigo.substring(codigo.length() - 2) : "");
    }

    /**
     * Identificacao 1:N pelo painel. Compara com todos e devolve o de maior confianca acima do limiar, nao o
     * primeiro (B11). Foto cadastrada que o servico nao le (BIOMETRIC_PHOTO_INVALID) e pulada; servico fora do
     * ar interrompe, para nao virar "nao reconhecido". Sem transacao, uma por vez, e a mais nova faz a anterior
     * desistir: a busca abandonada pela tela nao segue ocupando o servico (B12).
     */
    public ReconhecimentoFacialResponse processarReconhecimentoFacial(ReconhecimentoFacialRequest request) {
        long minha = ultimaIdentificacao.incrementAndGet();
        umaIdentificacaoPorVez.lock();
        try {
            return identificar(request, minha);
        } finally {
            umaIdentificacaoPorVez.unlock();
        }
    }

    /** Resultado da comparacao 1:N: o de maior confianca entre os que bateram, e quantas fotos o servico nao leu. */
    private record Candidato(Usuario usuario, double confianca, int ilegiveis, boolean substituida) {
        static Candidato substituido() {
            return new Candidato(null, -1, 0, true);
        }
    }

    /** Foto cadastrada ilegivel e pulada; outra falha do servico facial interrompe. Para se chegar uma identificacao mais nova. */
    private Candidato melhorCandidato(String fotoCapturada, List<Usuario> usuariosComFoto, long minha) {
        Usuario melhor = null;
        double melhorConfianca = -1;
        int ilegiveis = 0;
        for (Usuario u : usuariosComFoto) {
            if (ultimaIdentificacao.get() != minha) {
                return Candidato.substituido();
            }
            BiometriaClientService.BiometriaCompareResult result = compararOuPular(fotoCapturada, u);
            if (result == null) {
                ilegiveis++;
            } else if (result.isMatch() && result.getConfidence() > melhorConfianca) {
                melhor = u;
                melhorConfianca = result.getConfidence();
            }
        }
        return new Candidato(melhor, melhorConfianca, ilegiveis, false);
    }

    /** null quando a foto cadastrada desse apenado e ilegivel. */
    private BiometriaClientService.BiometriaCompareResult compararOuPular(String fotoCapturada, Usuario u) {
        try {
            return biometriaClientService.compararFaces(fotoCapturada, u.getFoto(), LIMIAR_IDENTIFICACAO);
        } catch (DomainException e) {
            if (!BiometriaClientService.FOTO_ILEGIVEL.equals(e.getCode())) {
                throw e;
            }
            return null;
        }
    }

    private ReconhecimentoFacialResponse identificar(ReconhecimentoFacialRequest request, long minha) {
        List<Usuario> usuariosComFoto = usuarioRepository.findAll().stream()
                .filter(u -> u.getFoto() != null && !u.getFoto().isBlank())
                .toList();

        Candidato candidato = melhorCandidato(request.fotoCapturadaBase64(), usuariosComFoto, minha);
        if (candidato.substituida()) {
            return ReconhecimentoFacialResponse.falha("Identificacao substituida por outra mais nova.");
        }
        Usuario melhor = candidato.usuario();
        double melhorConfianca = candidato.confianca();
        if (melhor == null && candidato.ilegiveis() > 0 && candidato.ilegiveis() == usuariosComFoto.size()) {
            throw new DomainException(BiometriaClientService.FOTO_ILEGIVEL,
                    "O servico facial nao conseguiu ler a foto enviada. Tire outra foto.", HttpStatus.UNPROCESSABLE_ENTITY);
        }

        LogAcessoApenado log = new LogAcessoApenado();
        log.setMetodo(MetodoAcesso.RECONHECIMENTO_FACIAL);
        if (melhor == null) {
            log.setSucesso(false);
            log.setMensagem("Rosto nao corresponde a nenhum apenado cadastrado");
            logAcessoRepository.save(log);
            return ReconhecimentoFacialResponse.falha("Rosto nao reconhecido na base de apenados cadastrados.");
        }
        log.setUsuario(melhor);
        log.setSucesso(true);
        log.setMensagem("Reconhecimento biometrico confirmado com confianca " + melhorConfianca);
        logAcessoRepository.save(log);
        return new ReconhecimentoFacialResponse(
                true,
                "Apenado reconhecido com sucesso!",
                melhor.getIdUsuario(),
                melhor.getNome(),
                melhor.getCodigo(),
                melhorConfianca
        );
    }
}
