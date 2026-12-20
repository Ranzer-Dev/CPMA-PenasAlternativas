package br.gov.sp.cpma.domain.service;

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

    public TotemService(
            TokenService tokenService,
            BiometriaClientService biometriaClientService,
            AdministradorRepository administradorRepository,
            UsuarioRepository usuarioRepository,
            CodigoAcessoApenadoRepository codigoAcessoRepository,
            LogAcessoApenadoRepository logAcessoRepository) {
        this.tokenService = tokenService;
        this.biometriaClientService = biometriaClientService;
        this.administradorRepository = administradorRepository;
        this.usuarioRepository = usuarioRepository;
        this.codigoAcessoRepository = codigoAcessoRepository;
        this.logAcessoRepository = logAcessoRepository;
    }

    @Transactional
    public CodigoAcessoResponse gerarCodigoAcesso(GerarCodigoAcessoRequest request) {
        Usuario usuario = usuarioRepository.findById(request.usuarioId())
                .orElseThrow(() -> new DomainException("USER_NOT_FOUND", "Apenado nao encontrado.", HttpStatus.NOT_FOUND));

        Administrador admin = administradorRepository.findById(request.adminId())
                .orElseThrow(() -> new DomainException("ADMIN_NOT_FOUND", "Administrador nao encontrado.", HttpStatus.NOT_FOUND));

        codigoAcessoRepository.findFirstByUsuarioIdUsuarioAndStatusOrderByDataGeracaoDesc(usuario.getIdUsuario(), StatusCodigoAcesso.ATIVO)
                .ifPresent(c -> {
                    c.setStatus(StatusCodigoAcesso.CANCELADO);
                    codigoAcessoRepository.save(c);
                });

        String codigo = String.format("%06d", random.nextInt(1000000));
        Instant now = Instant.now();
        Instant expiracao = now.plus(Duration.ofMinutes(request.minutosValidade()));

        CodigoAcessoApenado novoCodigo = new CodigoAcessoApenado();
        novoCodigo.setUsuario(usuario);
        novoCodigo.setAdministrador(admin);
        novoCodigo.setCodigo(codigo);
        novoCodigo.setDataGeracao(now);
        novoCodigo.setDataExpiracao(expiracao);
        novoCodigo.setStatus(StatusCodigoAcesso.ATIVO);

        CodigoAcessoApenado salvo = codigoAcessoRepository.save(novoCodigo);

        return new CodigoAcessoResponse(
                salvo.getCodigo(),
                usuario.getIdUsuario(),
                usuario.getNome(),
                salvo.getDataGeracao(),
                salvo.getDataExpiracao(),
                salvo.getStatus().name()
        );
    }

    @Transactional
    public ValidarCodigoEtapa1Response validarCodigoEtapa1(ValidarCodigoEtapa1Request request) {
        limite.exigirLivre(CODIGO_DO_TOTEM);
        CodigoAcessoApenado codigoAcesso = codigoAcessoRepository
                .findByCodigoAndStatus(request.codigo(), StatusCodigoAcesso.ATIVO)
                .orElse(null);

        if (codigoAcesso == null || codigoAcesso.getDataExpiracao().isBefore(Instant.now())) {
            limite.registrarErro(CODIGO_DO_TOTEM);
            LogAcessoApenado logFalha = new LogAcessoApenado();
            logFalha.setMetodo(MetodoAcesso.ETAPA1_CODIGO);
            logFalha.setSucesso(false);
            logFalha.setCodigoTentado(request.codigo());
            logFalha.setMensagem(codigoAcesso == null ? "Codigo nao encontrado ou inativo" : "Codigo expirado");
            logAcessoRepository.save(logFalha);

            throw new DomainException(
                    "INVALID_OR_EXPIRED_CODE",
                    "O codigo de acesso informado e invalido ou expirou.",
                    HttpStatus.BAD_REQUEST
            );
        }

        Usuario usuario = codigoAcesso.getUsuario();
        if (usuario.getFoto() == null || usuario.getFoto().isBlank()) {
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

    @Transactional
    public ValidarAcessoResponse validarBiometriaEtapa2(ValidarBiometriaEtapa2Request request) {
        limite.exigirLivre(CODIGO_DO_TOTEM);
        CodigoAcessoApenado codigoAcesso = codigoAcessoRepository
                .findByCodigoAndStatusWithLock(request.codigo(), StatusCodigoAcesso.ATIVO)
                .orElse(null);

        if (codigoAcesso == null || codigoAcesso.getDataExpiracao().isBefore(Instant.now())) {
            limite.registrarErro(CODIGO_DO_TOTEM);
            LogAcessoApenado logFalha = new LogAcessoApenado();
            logFalha.setMetodo(MetodoAcesso.ETAPA2_BIOMETRIA);
            logFalha.setSucesso(false);
            logFalha.setCodigoTentado(request.codigo());
            logFalha.setMensagem(codigoAcesso == null ? "Codigo nao encontrado ou inativo na 2a etapa" : "Codigo expirado na 2a etapa");
            logAcessoRepository.save(logFalha);

            throw new DomainException(
                    "INVALID_OR_EXPIRED_CODE",
                    "O codigo de acesso informado e invalido ou expirou.",
                    HttpStatus.BAD_REQUEST
            );
        }

        Usuario usuario = codigoAcesso.getUsuario();
        if (usuario.getFoto() == null || usuario.getFoto().isBlank()) {
            throw new DomainException(
                    "USER_PHOTO_NOT_REGISTERED",
                    "O apenado titular do codigo (" + usuario.getNome() + ") nao possui foto cadastrada no sistema.",
                    HttpStatus.BAD_REQUEST
            );
        }

        BiometriaClientService.BiometriaCompareResult result = biometriaClientService.compararFaces(
                request.fotoCapturadaBase64(),
                usuario.getFoto(),
                LIMIAR_TOTEM
        );

        if (!result.isMatch()) {
            LogAcessoApenado logFalha = new LogAcessoApenado();
            logFalha.setUsuario(usuario);
            logFalha.setCodigoAcesso(codigoAcesso);
            logFalha.setMetodo(MetodoAcesso.ETAPA2_BIOMETRIA);
            logFalha.setSucesso(false);
            logFalha.setCodigoTentado(request.codigo());
            logFalha.setMensagem("Falha biometrica: rosto nao confere com titular " + usuario.getNome() + " (confianca: " + result.getConfidence() + ")");
            logAcessoRepository.save(logFalha);

            throw new DomainException(
                    "BIOMETRIA_MISMATCH",
                    "Reconhecimento facial nao corresponde ao apenado titular do codigo (" + usuario.getNome() + "). Tente novamente ou dirija-se ao balcao.",
                    HttpStatus.FORBIDDEN
            );
        }

        codigoAcesso.setStatus(StatusCodigoAcesso.USADO);
        codigoAcesso.setDataUso(Instant.now());
        codigoAcessoRepository.save(codigoAcesso);

        LogAcessoApenado logSucesso = new LogAcessoApenado();
        logSucesso.setUsuario(usuario);
        logSucesso.setCodigoAcesso(codigoAcesso);
        logSucesso.setMetodo(MetodoAcesso.ETAPA2_BIOMETRIA);
        logSucesso.setSucesso(true);
        logSucesso.setCodigoTentado(request.codigo());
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

    @Transactional
    public ReconhecimentoFacialResponse processarReconhecimentoFacial(ReconhecimentoFacialRequest request) {
        List<Usuario> usuariosComFoto = usuarioRepository.findAll().stream()
                .filter(u -> u.getFoto() != null && !u.getFoto().isBlank())
                .toList();

        for (Usuario u : usuariosComFoto) {
            BiometriaClientService.BiometriaCompareResult result = biometriaClientService.compararFaces(
                    request.fotoCapturadaBase64(),
                    u.getFoto(),
                    LIMIAR_IDENTIFICACAO
            );

            if (result.isMatch()) {
                LogAcessoApenado log = new LogAcessoApenado();
                log.setUsuario(u);
                log.setMetodo(MetodoAcesso.RECONHECIMENTO_FACIAL);
                log.setSucesso(true);
                log.setMensagem("Reconhecimento biometrico confirmado com confianca " + result.getConfidence());
                logAcessoRepository.save(log);

                return new ReconhecimentoFacialResponse(
                        true,
                        "Apenado reconhecido com sucesso!",
                        u.getIdUsuario(),
                        u.getNome(),
                        u.getCodigo(),
                        result.getConfidence()
                );
            }
        }

        LogAcessoApenado logFalha = new LogAcessoApenado();
        logFalha.setMetodo(MetodoAcesso.RECONHECIMENTO_FACIAL);
        logFalha.setSucesso(false);
        logFalha.setMensagem("Rosto nao corresponde a nenhum apenado cadastrado");
        logAcessoRepository.save(logFalha);

        return ReconhecimentoFacialResponse.falha("Rosto nao reconhecido na base de apenados cadastrados.");
    }
}
