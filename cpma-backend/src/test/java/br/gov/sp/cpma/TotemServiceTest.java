package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.entity.StatusCodigoAcesso;
import br.gov.sp.cpma.api.dto.*;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.entity.Administrador;
import br.gov.sp.cpma.domain.entity.CodigoAcessoApenado;
import br.gov.sp.cpma.domain.entity.LogAcessoApenado;
import br.gov.sp.cpma.domain.entity.MetodoAcesso;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.AdministradorRepository;
import br.gov.sp.cpma.domain.repository.CodigoAcessoApenadoRepository;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import br.gov.sp.cpma.domain.repository.UsuarioRepository;
import br.gov.sp.cpma.domain.service.BiometriaClientService;
import br.gov.sp.cpma.domain.service.TokenService;
import br.gov.sp.cpma.domain.service.TotemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class TotemServiceTest {

    @Mock
    private TokenService tokenService;

    @Mock
    private BiometriaClientService biometriaClientService;

    @Mock
    private AdministradorRepository administradorRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private CodigoAcessoApenadoRepository codigoAcessoRepository;

    @Mock
    private LogAcessoApenadoRepository logAcessoRepository;

    @InjectMocks
    private TotemService totemService;

    private Administrador admin;
    private Usuario usuario;

    @BeforeEach
    void setUp() {
        admin = new Administrador();
        admin.setIdAdmin(1L);
        admin.setNome("Admin Teste");

        usuario = new Usuario();
        usuario.setIdUsuario(10L);
        usuario.setNome("Apenado Silva");
        usuario.setCpf("12345678900");
        usuario.setCodigo("APN-2026-001");
        usuario.setFoto("base64_foto_cadastrada");
    }

    @Test
    @DisplayName("Deve gerar codigo de acesso cancelando codigo ativo anterior")
    void deveGerarCodigoAcessoComSucesso() {
        GerarCodigoAcessoRequest request = new GerarCodigoAcessoRequest();
        request.setUsuarioId(10L);
        request.setAdminId(1L);
        request.setMinutosValidade(60);

        CodigoAcessoApenado codigoAnterior = new CodigoAcessoApenado();
        codigoAnterior.setStatus(StatusCodigoAcesso.ATIVO);

        when(usuarioRepository.findById(10L)).thenReturn(Optional.of(usuario));
        when(administradorRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(codigoAcessoRepository.findFirstByUsuarioIdUsuarioAndStatusOrderByDataGeracaoDesc(10L, StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigoAnterior));

        when(codigoAcessoRepository.save(any(CodigoAcessoApenado.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CodigoAcessoResponse response = totemService.gerarCodigoAcesso(request);

        assertNotNull(response);
        assertEquals(6, response.getCodigo().length());
        assertEquals("Apenado Silva", response.getUsuarioNome());
        assertEquals("ATIVO", response.getStatus());
        assertEquals(StatusCodigoAcesso.CANCELADO, codigoAnterior.getStatus());
    }

    @Test
    @DisplayName("Deve processar reconhecimento facial com sucesso quando houver match")
    void deveProcessarReconhecimentoFacialComSucesso() {
        ReconhecimentoFacialRequest request = new ReconhecimentoFacialRequest();
        request.setFotoCapturadaBase64("base64_capturada");
        request.setThreshold(0.65);

        when(usuarioRepository.findAll()).thenReturn(List.of(usuario));
        when(biometriaClientService.compararFaces("base64_capturada", "base64_foto_cadastrada", 0.65))
                .thenReturn(new BiometriaClientService.BiometriaCompareResult(true, 0.92));

        ReconhecimentoFacialResponse response = totemService.processarReconhecimentoFacial(request);

        assertTrue(response.isSucesso());
        assertEquals("Apenado Silva", response.getUsuarioNome());
        assertEquals(0.92, response.getConfidence());
        verify(logAcessoRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("Deve retornar falha quando nenhum apenado corresponder a foto")
    void deveRetornarFalhaQuandoNenhumRostoCorresponder() {
        ReconhecimentoFacialRequest request = new ReconhecimentoFacialRequest();
        request.setFotoCapturadaBase64("base64_desconhecido");
        request.setThreshold(0.65);

        when(usuarioRepository.findAll()).thenReturn(List.of(usuario));
        when(biometriaClientService.compararFaces(eq("base64_desconhecido"), any(), eq(0.65)))
                .thenReturn(new BiometriaClientService.BiometriaCompareResult(false, 0.30));

        ReconhecimentoFacialResponse response = totemService.processarReconhecimentoFacial(request);

        assertFalse(response.isSucesso());
        verify(logAcessoRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("Deve validar codigo etapa 1 com sucesso e indicar biometria obrigatoria")
    void deveValidarCodigoEtapa1ComSucesso() {
        ValidarCodigoEtapa1Request request = new ValidarCodigoEtapa1Request();
        request.setCodigo("123456");

        CodigoAcessoApenado codigo = new CodigoAcessoApenado();
        codigo.setCodigo("123456");
        codigo.setStatus(StatusCodigoAcesso.ATIVO);
        codigo.setDataExpiracao(LocalDateTime.now().plusHours(2));
        codigo.setUsuario(usuario);

        when(codigoAcessoRepository.findByCodigoAndStatus("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigo));

        ValidarCodigoEtapa1Response response = totemService.validarCodigoEtapa1(request);

        assertTrue(response.isSucesso());
        assertEquals("Apenado Silva", response.getUsuarioNome());
        assertTrue(response.isEtapaBiometriaObrigatoria());
        assertEquals(StatusCodigoAcesso.ATIVO, codigo.getStatus());
    }

    @Test
    @DisplayName("Deve rejeitar etapa 1 se o apenado nao tiver foto cadastrada")
    void deveRejeitarEtapa1SemFotoCadastrada() {
        ValidarCodigoEtapa1Request request = new ValidarCodigoEtapa1Request();
        request.setCodigo("123456");

        Usuario usuarioSemFoto = new Usuario();
        usuarioSemFoto.setIdUsuario(2L);
        usuarioSemFoto.setNome("Apenado Sem Foto");
        usuarioSemFoto.setFoto(null);

        CodigoAcessoApenado codigo = new CodigoAcessoApenado();
        codigo.setCodigo("123456");
        codigo.setStatus(StatusCodigoAcesso.ATIVO);
        codigo.setDataExpiracao(LocalDateTime.now().plusHours(2));
        codigo.setUsuario(usuarioSemFoto);

        when(codigoAcessoRepository.findByCodigoAndStatus("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigo));

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarCodigoEtapa1(request));
        assertEquals("USER_PHOTO_NOT_REGISTERED", ex.getCode());
    }

    @Test
    @DisplayName("Deve validar etapa 2 de biometria com sucesso e marcar codigo como USADO")
    void deveValidarBiometriaEtapa2ComSucesso() {
        ValidarBiometriaEtapa2Request request = new ValidarBiometriaEtapa2Request();
        request.setCodigo("123456");
        request.setFotoCapturadaBase64("base64_camera_totem");
        request.setThreshold(0.65);

        CodigoAcessoApenado codigo = new CodigoAcessoApenado();
        codigo.setCodigo("123456");
        codigo.setStatus(StatusCodigoAcesso.ATIVO);
        codigo.setDataExpiracao(LocalDateTime.now().plusHours(2));
        codigo.setUsuario(usuario);

        when(codigoAcessoRepository.findByCodigoAndStatusWithLock("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigo));
        when(biometriaClientService.compararFaces("base64_camera_totem", "base64_foto_cadastrada", 0.65))
                .thenReturn(new BiometriaClientService.BiometriaCompareResult(true, 0.95));

        ValidarAcessoResponse response = totemService.validarBiometriaEtapa2(request);

        assertTrue(response.isSucesso());
        assertEquals(StatusCodigoAcesso.USADO, codigo.getStatus());
        assertNotNull(codigo.getDataUso());
        verify(codigoAcessoRepository, times(1)).save(codigo);
        verify(logAcessoRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("Deve rejeitar etapa 2 se o reconhecimento biometrico falhar")
    void deveRejeitarBiometriaEtapa2QuandoNaoCorresponder() {
        ValidarBiometriaEtapa2Request request = new ValidarBiometriaEtapa2Request();
        request.setCodigo("123456");
        request.setFotoCapturadaBase64("base64_impostor");
        request.setThreshold(0.65);

        CodigoAcessoApenado codigo = new CodigoAcessoApenado();
        codigo.setCodigo("123456");
        codigo.setStatus(StatusCodigoAcesso.ATIVO);
        codigo.setDataExpiracao(LocalDateTime.now().plusHours(2));
        codigo.setUsuario(usuario);

        when(codigoAcessoRepository.findByCodigoAndStatusWithLock("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigo));
        when(biometriaClientService.compararFaces("base64_impostor", "base64_foto_cadastrada", 0.65))
                .thenReturn(new BiometriaClientService.BiometriaCompareResult(false, 0.25));

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarBiometriaEtapa2(request));
        assertEquals("BIOMETRIA_MISMATCH", ex.getCode());
        assertEquals(StatusCodigoAcesso.ATIVO, codigo.getStatus());
        verify(codigoAcessoRepository, never()).save(codigo);
    }

    // ---- 2FA do Totem: etapa 1 (codigo) e etapa 2 (biometria) ----

    private CodigoAcessoApenado codigoAtivo(LocalDateTime expiracao) {
        CodigoAcessoApenado codigo = new CodigoAcessoApenado();
        codigo.setUsuario(usuario);
        codigo.setAdministrador(admin);
        codigo.setCodigo("123456");
        codigo.setStatus(StatusCodigoAcesso.ATIVO);
        codigo.setDataExpiracao(expiracao);
        return codigo;
    }

    private ValidarCodigoEtapa1Request pedidoEtapa1() {
        ValidarCodigoEtapa1Request request = new ValidarCodigoEtapa1Request();
        request.setCodigo("123456");
        return request;
    }

    private ValidarBiometriaEtapa2Request pedidoEtapa2() {
        ValidarBiometriaEtapa2Request request = new ValidarBiometriaEtapa2Request();
        request.setCodigo("123456");
        request.setFotoCapturadaBase64("base64_capturada");
        return request;
    }

    private LogAcessoApenado logGravado() {
        ArgumentCaptor<LogAcessoApenado> captor = ArgumentCaptor.forClass(LogAcessoApenado.class);
        verify(logAcessoRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Etapa 1: codigo inexistente ou inativo e recusado e auditado")
    void etapa1RecusaCodigoInexistente() {
        when(codigoAcessoRepository.findByCodigoAndStatus("123456", StatusCodigoAcesso.ATIVO)).thenReturn(Optional.empty());

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarCodigoEtapa1(pedidoEtapa1()));

        assertEquals("INVALID_OR_EXPIRED_CODE", ex.getCode());
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        LogAcessoApenado log = logGravado();
        assertEquals(MetodoAcesso.ETAPA1_CODIGO, log.getMetodo());
        assertFalse(log.isSucesso());
        assertEquals("Codigo nao encontrado ou inativo", log.getMensagem());
    }

    @Test
    @DisplayName("Etapa 1: codigo expirado e recusado e auditado")
    void etapa1RecusaCodigoExpirado() {
        when(codigoAcessoRepository.findByCodigoAndStatus("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigoAtivo(LocalDateTime.now().minusMinutes(1))));

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarCodigoEtapa1(pedidoEtapa1()));

        assertEquals("INVALID_OR_EXPIRED_CODE", ex.getCode());
        assertEquals("Codigo expirado", logGravado().getMensagem());
    }

    @Test
    @DisplayName("Etapa 2: codigo expirado e recusado antes de consultar a biometria")
    void etapa2RecusaCodigoExpirado() {
        when(codigoAcessoRepository.findByCodigoAndStatusWithLock("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigoAtivo(LocalDateTime.now().minusMinutes(1))));

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarBiometriaEtapa2(pedidoEtapa2()));

        assertEquals("INVALID_OR_EXPIRED_CODE", ex.getCode());
        assertEquals("Codigo expirado na 2a etapa", logGravado().getMensagem());
        verifyNoInteractions(biometriaClientService, tokenService);
    }

    @Test
    @DisplayName("Etapa 2: apenado sem foto cadastrada e recusado sem consultar a biometria")
    void etapa2RecusaApenadoSemFoto() {
        usuario.setFoto(null);
        when(codigoAcessoRepository.findByCodigoAndStatusWithLock("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigoAtivo(LocalDateTime.now().plusMinutes(10))));

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarBiometriaEtapa2(pedidoEtapa2()));

        assertEquals("USER_PHOTO_NOT_REGISTERED", ex.getCode());
        verifyNoInteractions(biometriaClientService, logAcessoRepository);
    }
}
