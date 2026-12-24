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

import java.time.Duration;
import java.time.Instant;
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

    @Mock
    private br.gov.sp.cpma.domain.service.RegistroDeEventos eventos;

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
        GerarCodigoAcessoRequest request = new GerarCodigoAcessoRequest(10L, 1L, 60);

        when(usuarioRepository.findByIdWithLock(10L)).thenReturn(Optional.of(usuario));
        when(administradorRepository.findById(1L)).thenReturn(Optional.of(admin));

        when(codigoAcessoRepository.save(any(CodigoAcessoApenado.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CodigoAcessoResponse response = totemService.gerarCodigoAcesso(request);

        assertNotNull(response);
        assertEquals(6, response.codigo().length());
        assertEquals("Apenado Silva", response.usuarioNome());
        assertEquals("ATIVO", response.status());
        verify(codigoAcessoRepository).cancelarAtivos(10L, StatusCodigoAcesso.CANCELADO, StatusCodigoAcesso.ATIVO);
    }

    @Test
    @DisplayName("Deve processar reconhecimento facial com sucesso quando houver match")
    void deveProcessarReconhecimentoFacialComSucesso() {
        ReconhecimentoFacialRequest request = new ReconhecimentoFacialRequest("base64_capturada");

        when(usuarioRepository.findAll()).thenReturn(List.of(usuario));
        when(biometriaClientService.compararFaces("base64_capturada", "base64_foto_cadastrada", 0.7))
                .thenReturn(new BiometriaClientService.BiometriaCompareResult(true, 0.92));

        ReconhecimentoFacialResponse response = totemService.processarReconhecimentoFacial(request);

        assertTrue(response.isSucesso());
        assertEquals("Apenado Silva", response.getUsuarioNome());
        assertEquals(0.92, response.getConfidence());
        LogAcessoApenado log = logGravado();
        assertTrue(log.isSucesso());
        assertEquals(usuario, log.getUsuario());
    }

    @Test
    @DisplayName("Identificacao: quem nao tem foto e pulado, e base sem nenhuma foto e so \"nao reconhecido\"")
    void identificacaoSemFotosCadastradas() {
        Usuario semFoto = new Usuario();
        Usuario fotoEmBranco = new Usuario();
        fotoEmBranco.setFoto(" ");
        when(usuarioRepository.findAll()).thenReturn(List.of(semFoto, fotoEmBranco));

        assertFalse(totemService.processarReconhecimentoFacial(new ReconhecimentoFacialRequest("f")).isSucesso());

        verifyNoInteractions(biometriaClientService);
    }

    @Test
    @DisplayName("Identificacao: se chega outra mais nova, a antiga para, sem comparar o resto nem gravar log")
    void identificacaoSubstituida() {
        java.util.concurrent.atomic.AtomicLong ultima = (java.util.concurrent.atomic.AtomicLong)
                org.springframework.test.util.ReflectionTestUtils.getField(totemService, "ultimaIdentificacao");
        when(usuarioRepository.findAll()).thenReturn(List.of(usuario, usuario));
        when(biometriaClientService.compararFaces(any(), any(), anyDouble())).thenAnswer(inv -> {
            ultima.incrementAndGet(); // outro pedido chegou durante a primeira comparacao
            return new BiometriaClientService.BiometriaCompareResult(true, 0.95);
        });

        ReconhecimentoFacialResponse resposta = totemService.processarReconhecimentoFacial(new ReconhecimentoFacialRequest("f"));

        assertFalse(resposta.isSucesso());
        assertNull(resposta.getUsuarioNome());
        verify(biometriaClientService, times(1)).compararFaces(any(), any(), anyDouble());
        verifyNoInteractions(logAcessoRepository);
    }

    @Test
    @DisplayName("Identificacao: se a unica comparacao e ilegivel, pede outra foto (422)")
    void identificacaoUnicaIlegivel() {
        when(usuarioRepository.findAll()).thenReturn(List.of(usuario));
        when(biometriaClientService.compararFaces(any(), any(), anyDouble())).thenThrow(
                new DomainException(BiometriaClientService.FOTO_ILEGIVEL, "ilegivel", HttpStatus.UNPROCESSABLE_ENTITY));

        DomainException ex = assertThrows(DomainException.class,
                () -> totemService.processarReconhecimentoFacial(new ReconhecimentoFacialRequest("f")));

        assertEquals(BiometriaClientService.FOTO_ILEGIVEL, ex.getCode());
    }

    @Test
    @DisplayName("Sem numero livre em 50 sorteios, responde CODIGO_INDISPONIVEL (503) e nao grava")
    void semNumeroLivre() {
        when(usuarioRepository.findByIdWithLock(10L)).thenReturn(Optional.of(usuario));
        when(administradorRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(codigoAcessoRepository.existsByCodigoAndStatus(any(), eq(StatusCodigoAcesso.ATIVO))).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class,
                () -> totemService.gerarCodigoAcesso(new GerarCodigoAcessoRequest(10L, 1L, 60)));

        assertEquals("CODIGO_INDISPONIVEL", ex.getCode());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        verify(codigoAcessoRepository, times(50)).existsByCodigoAndStatus(any(), eq(StatusCodigoAcesso.ATIVO));
        verify(codigoAcessoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve retornar falha quando nenhum apenado corresponder a foto")
    void deveRetornarFalhaQuandoNenhumRostoCorresponder() {
        ReconhecimentoFacialRequest request = new ReconhecimentoFacialRequest("base64_desconhecido");

        when(usuarioRepository.findAll()).thenReturn(List.of(usuario));
        when(biometriaClientService.compararFaces(eq("base64_desconhecido"), any(), eq(0.7)))
                .thenReturn(new BiometriaClientService.BiometriaCompareResult(false, 0.30));

        ReconhecimentoFacialResponse response = totemService.processarReconhecimentoFacial(request);

        assertFalse(response.isSucesso());
        ArgumentCaptor<LogAcessoApenado> captor = ArgumentCaptor.forClass(LogAcessoApenado.class);
        verify(logAcessoRepository, times(1)).save(captor.capture());
        assertFalse(captor.getValue().isSucesso());
        assertEquals(MetodoAcesso.RECONHECIMENTO_FACIAL, captor.getValue().getMetodo());
        assertNull(captor.getValue().getUsuario());
    }

    @Test
    @DisplayName("Deve validar codigo etapa 1 com sucesso e indicar biometria obrigatoria")
    void deveValidarCodigoEtapa1ComSucesso() {
        ValidarCodigoEtapa1Request request = new ValidarCodigoEtapa1Request("123456", null);

        CodigoAcessoApenado codigo = new CodigoAcessoApenado();
        codigo.setCodigo("123456");
        codigo.setStatus(StatusCodigoAcesso.ATIVO);
        codigo.setDataExpiracao(Instant.now().plus(Duration.ofHours(2)));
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
        ValidarCodigoEtapa1Request request = new ValidarCodigoEtapa1Request("123456", null);

        Usuario usuarioSemFoto = new Usuario();
        usuarioSemFoto.setIdUsuario(2L);
        usuarioSemFoto.setNome("Apenado Sem Foto");
        usuarioSemFoto.setFoto(null);

        CodigoAcessoApenado codigo = new CodigoAcessoApenado();
        codigo.setCodigo("123456");
        codigo.setStatus(StatusCodigoAcesso.ATIVO);
        codigo.setDataExpiracao(Instant.now().plus(Duration.ofHours(2)));
        codigo.setUsuario(usuarioSemFoto);

        when(codigoAcessoRepository.findByCodigoAndStatus("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigo));

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarCodigoEtapa1(request));
        assertEquals("USER_PHOTO_NOT_REGISTERED", ex.getCode());
    }

    @Test
    @DisplayName("Deve validar etapa 2 de biometria com sucesso e marcar codigo como USADO")
    void deveValidarBiometriaEtapa2ComSucesso() {
        ValidarBiometriaEtapa2Request request = new ValidarBiometriaEtapa2Request("123456", "base64_camera_totem", null);

        CodigoAcessoApenado codigo = new CodigoAcessoApenado();
        codigo.setCodigo("123456");
        codigo.setStatus(StatusCodigoAcesso.ATIVO);
        codigo.setDataExpiracao(Instant.now().plus(Duration.ofHours(2)));
        codigo.setUsuario(usuario);

        when(codigoAcessoRepository.findComApenado("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigo));
        codigo.setIdCodigoAcesso(5L);
        when(biometriaClientService.compararFaces("base64_camera_totem", "base64_foto_cadastrada", 0.6))
                .thenReturn(new BiometriaClientService.BiometriaCompareResult(true, 0.95));
        when(codigoAcessoRepository.consumir(eq(5L), any(), eq(StatusCodigoAcesso.USADO), eq(StatusCodigoAcesso.ATIVO))).thenReturn(1);

        ValidarAcessoResponse response = totemService.validarBiometriaEtapa2(request);

        assertTrue(response.isSucesso());
        verify(codigoAcessoRepository, times(1)).consumir(eq(5L), any(), eq(StatusCodigoAcesso.USADO), eq(StatusCodigoAcesso.ATIVO));
        verify(logAcessoRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("Deve rejeitar etapa 2 se o reconhecimento biometrico falhar")
    void deveRejeitarBiometriaEtapa2QuandoNaoCorresponder() {
        ValidarBiometriaEtapa2Request request = new ValidarBiometriaEtapa2Request("123456", "base64_impostor", null);

        CodigoAcessoApenado codigo = new CodigoAcessoApenado();
        codigo.setCodigo("123456");
        codigo.setStatus(StatusCodigoAcesso.ATIVO);
        codigo.setDataExpiracao(Instant.now().plus(Duration.ofHours(2)));
        codigo.setUsuario(usuario);

        when(codigoAcessoRepository.findComApenado("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigo));
        when(biometriaClientService.compararFaces("base64_impostor", "base64_foto_cadastrada", 0.6))
                .thenReturn(new BiometriaClientService.BiometriaCompareResult(false, 0.25));

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarBiometriaEtapa2(request));
        assertEquals("BIOMETRIA_MISMATCH", ex.getCode());
        verify(codigoAcessoRepository, never()).consumir(any(), any(), any(), any());
    }

    // ---- 2FA do Totem: etapa 1 (codigo) e etapa 2 (biometria) ----

    private CodigoAcessoApenado codigoAtivo(Instant expiracao) {
        CodigoAcessoApenado codigo = new CodigoAcessoApenado();
        codigo.setUsuario(usuario);
        codigo.setAdministrador(admin);
        codigo.setCodigo("123456");
        codigo.setStatus(StatusCodigoAcesso.ATIVO);
        codigo.setDataExpiracao(expiracao);
        return codigo;
    }

    private ValidarCodigoEtapa1Request pedidoEtapa1() {
        ValidarCodigoEtapa1Request request = new ValidarCodigoEtapa1Request("123456", null);
        return request;
    }

    private ValidarBiometriaEtapa2Request pedidoEtapa2() {
        ValidarBiometriaEtapa2Request request = new ValidarBiometriaEtapa2Request("123456", "base64_capturada", null);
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
                .thenReturn(Optional.of(codigoAtivo(Instant.now().minus(Duration.ofMinutes(1)))));

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarCodigoEtapa1(pedidoEtapa1()));

        assertEquals("INVALID_OR_EXPIRED_CODE", ex.getCode());
        assertEquals("Codigo expirado", logGravado().getMensagem());
    }

    @Test
    @DisplayName("Etapa 2: codigo expirado e recusado antes de consultar a biometria")
    void etapa2RecusaCodigoExpirado() {
        when(codigoAcessoRepository.findComApenado("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigoAtivo(Instant.now().minus(Duration.ofMinutes(1)))));

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarBiometriaEtapa2(pedidoEtapa2()));

        assertEquals("INVALID_OR_EXPIRED_CODE", ex.getCode());
        assertEquals("Codigo expirado na 2a etapa", logGravado().getMensagem());
        verifyNoInteractions(biometriaClientService, tokenService);
    }

    @Test
    @DisplayName("Etapa 2: apenado sem foto cadastrada e recusado sem consultar a biometria")
    void etapa2RecusaApenadoSemFoto() {
        usuario.setFoto(null);
        when(codigoAcessoRepository.findComApenado("123456", StatusCodigoAcesso.ATIVO))
                .thenReturn(Optional.of(codigoAtivo(Instant.now().plus(Duration.ofMinutes(10)))));

        DomainException ex = assertThrows(DomainException.class, () -> totemService.validarBiometriaEtapa2(pedidoEtapa2()));

        assertEquals("USER_PHOTO_NOT_REGISTERED", ex.getCode());
        assertEquals("Apenado sem foto cadastrada", logGravado().getMensagem());
        verifyNoInteractions(biometriaClientService);
    }

    @Test
    @DisplayName("Dez codigos errados bloqueiam as duas etapas por um tempo, sem consultar mais o banco")
    void limiteDeCodigosErrados() {
        for (int i = 0; i < 10; i++) {
            assertThrows(DomainException.class, () -> totemService.validarCodigoEtapa1(new ValidarCodigoEtapa1Request("000000", null)));
        }
        org.mockito.Mockito.clearInvocations(codigoAcessoRepository);

        DomainException etapa1 = assertThrows(DomainException.class, () -> totemService.validarCodigoEtapa1(new ValidarCodigoEtapa1Request("123456", null)));
        DomainException etapa2 = assertThrows(DomainException.class, () -> totemService.validarBiometriaEtapa2(new ValidarBiometriaEtapa2Request("123456", "x", null)));

        assertEquals("TOO_MANY_ATTEMPTS", etapa1.getCode());
        assertEquals("TOO_MANY_ATTEMPTS", etapa2.getCode());
        org.mockito.Mockito.verifyNoInteractions(codigoAcessoRepository);
    }
}
