package br.gov.sp.cpma;

import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.TokenService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.*;

public class TokenServiceTest {

    private static final String SECRET_LONGO = "chave-secreta-para-testes-unitarios-jwt-cpma-backend-2026";

    @Test
    @DisplayName("Deve gerar token admin com claims estruturados")
    void deveGerarTokenAdmin() {
        TokenService tokenService = new TokenService(SECRET_LONGO, 12);

        String token = tokenService.gerarTokenAdmin(10L, "98765432100", "Coordenador", 2, 3);
        Claims claims = tokenService.validarToken(token);

        // B98 (L06-06): antes so conferia que o token nao era vazio
        assertEquals("10", claims.getSubject());
        assertEquals("ADMIN", claims.get("type"));
        assertEquals("98765432100", claims.get("cpf"));
        assertEquals("Coordenador", claims.get("nome"));
        assertEquals(2, ((Number) claims.get("nivelPermissao")).intValue());
        assertEquals(3, ((Number) claims.get("versao")).intValue());
        long segundos = (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000;
        assertEquals(12 * 3600, segundos);
    }

    @Test
    @DisplayName("B98: token vencido e TOKEN_EXPIRED; assinado com outra chave e INVALID_TOKEN")
    void vencidoEDeOutraChave() {
        TokenService vencido = new TokenService(SECRET_LONGO, -1);
        String velho = vencido.gerarTokenAdmin(1L, "1", "a", 1);
        DomainException exVencido = assertThrows(DomainException.class, () -> vencido.validarToken(velho));
        assertEquals("TOKEN_EXPIRED", exVencido.getCode());
        assertEquals(HttpStatus.UNAUTHORIZED, exVencido.getStatus());

        String deOutro = new TokenService("outra-chave-secreta-com-mais-de-32-bytes-cpma", 24).gerarTokenAdmin(1L, "1", "a", 1);
        DomainException exOutro = assertThrows(DomainException.class, () -> new TokenService(SECRET_LONGO, 24).validarToken(deOutro));
        assertEquals("INVALID_TOKEN", exOutro.getCode());
    }

    @Test
    @DisplayName("Deve gerar e validar token de sessao do apenado com claims corretos")
    void deveGerarEValidarTokenSessaoApenado() {
        TokenService tokenService = new TokenService(SECRET_LONGO, 24);

        String token = tokenService.gerarTokenSessaoApenado(7L, "Carlos Silva", "APN-001");
        Claims claims = tokenService.validarToken(token);

        assertEquals("7", claims.getSubject());
        assertEquals("APENADO_SESSION", claims.get("type"));
        assertEquals(7, ((Number) claims.get("usuarioId")).longValue());
        assertEquals("APN-001", claims.get("codigo"));
    }

    @Test
    @DisplayName("Deve validar token com prefixo Bearer")
    void deveValidarTokenComPrefixoBearer() {
        TokenService tokenService = new TokenService(SECRET_LONGO, 24);
        String token = tokenService.gerarTokenAdmin(2L, "12345678900", "Admin Teste", 1);

        Claims claims = tokenService.validarToken("Bearer " + token);

        assertEquals("ADMIN", claims.get("type"));
    }

    @Test
    @DisplayName("Deve lancar excecao quando token for nulo ou vazio")
    void deveLancarExcecaoQuandoTokenForNuloOuVazio() {
        TokenService tokenService = new TokenService(SECRET_LONGO, 24);

        DomainException exNull = assertThrows(DomainException.class, () -> tokenService.validarToken(null));
        assertEquals("TOKEN_REQUIRED", exNull.getCode());
        assertEquals(HttpStatus.UNAUTHORIZED, exNull.getStatus());

        DomainException exBlank = assertThrows(DomainException.class, () -> tokenService.validarToken("   "));
        assertEquals("TOKEN_REQUIRED", exBlank.getCode());
    }

    @Test
    @DisplayName("Deve rejeitar token com assinatura corrompida")
    void deveRejeitarTokenCorrompido() {
        TokenService tokenService = new TokenService(SECRET_LONGO, 24);
        String token = tokenService.gerarTokenAdmin(1L, "12345678900", "Admin Teste", 1);
        String tokenAdulterado = token.substring(0, token.length() - 5) + "abcde";

        DomainException ex = assertThrows(DomainException.class, () -> tokenService.validarToken(tokenAdulterado));
        assertEquals("INVALID_TOKEN", ex.getCode());
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }

    @Test
    @DisplayName("Deve inicializar com chave curta aplicando padding de seguranca de 32 bytes")
    void deveInicializarComChaveCurta() {
        TokenService tokenService = new TokenService("chave-curta", 24);
        String token = tokenService.gerarTokenAdmin(1L, "12345678900", "Admin Teste", 1);

        Claims claims = tokenService.validarToken(token);

        assertEquals("ADMIN", claims.get("type"));
    }

    @Test
    @DisplayName("Sem segredo configurado, cada servidor sorteia o seu: token de um nao vale no outro")
    void semSegredoSorteiaUm() {
        TokenService servidor = new TokenService("", 24);
        String token = servidor.gerarTokenAdmin(1L, "1", "a", 1);

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> servidor.validarToken(token));
        org.junit.jupiter.api.Assertions.assertThrows(br.gov.sp.cpma.api.exception.DomainException.class, () -> new TokenService("", 24).validarToken(token));
    }

    @Test
    @DisplayName("B17: a sessao do apenado vale no maximo 5 minutos (a tela fecha em ate 90 s)")
    void sessaoDoApenadoECurta() {
        TokenService tokenService = new TokenService(SECRET_LONGO, 24);
        Claims claims = tokenService.validarToken(tokenService.gerarTokenSessaoApenado(7L, "Carlos", "1a"));
        long segundos = (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000;
        assertEquals(5 * 60, segundos);
        assertEquals("Carlos", claims.get("usuarioNome"));
    }
}
