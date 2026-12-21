package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.api.exception.DomainException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Service
public class TokenService {

    private final SecretKey key;
    private final long expirationHours;

    public TokenService(
            @Value("${cpma.security.jwt.secret}") String secret,
            @Value("${cpma.security.jwt.expiration-hours:24}") long expirationHours) {
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secret.isBlank()) {
            this.key = Jwts.SIG.HS256.key().build();
        } else if (secretBytes.length < 32) {
            byte[] padded = new byte[32];
            System.arraycopy(secretBytes, 0, padded, 0, Math.min(secretBytes.length, 32));
            this.key = Keys.hmacShaKeyFor(padded);
        } else {
            this.key = Keys.hmacShaKeyFor(secretBytes);
        }
        this.expirationHours = expirationHours;
    }

    /** Token de versao 0: o de quem nunca trocou a senha depois da V8. */
    public String gerarTokenAdmin(Long adminId, String cpf, String nome, int nivelPermissao) {
        return gerarTokenAdmin(adminId, cpf, nome, nivelPermissao, 0);
    }

    /** A versao da sessao vai no token; o AdminAuthFilter a confere com a do banco a cada pedido (B16). */
    public String gerarTokenAdmin(Long adminId, String cpf, String nome, int nivelPermissao, int versaoSessao) {
        Instant now = Instant.now();
        Instant expiry = now.plus(expirationHours, ChronoUnit.HOURS);

        return Jwts.builder()
                .subject(String.valueOf(adminId))
                .claim("type", "ADMIN")
                .claim("cpf", cpf)
                .claim("nome", nome)
                .claim("nivelPermissao", nivelPermissao)
                .claim("versao", versaoSessao)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(key)
                .compact();
    }

    public String gerarTokenSessaoApenado(Long usuarioId, String usuarioNome, String codigo) {
        Instant now = Instant.now();
        // 5 minutos: o prontuario fecha sozinho em ate 90 s, e o token nao deve sobreviver muito a ele (B17)
        Instant expiry = now.plus(5, ChronoUnit.MINUTES);

        return Jwts.builder()
                .subject(String.valueOf(usuarioId))
                .claim("type", "APENADO_SESSION")
                .claim("usuarioId", usuarioId)
                .claim("usuarioNome", usuarioNome)
                .claim("codigo", codigo)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(key)
                .compact();
    }

    public Claims validarToken(String token) {
        if (token == null || token.isBlank()) {
            throw new DomainException("TOKEN_REQUIRED", "Token de autorizacao obrigatorio.", HttpStatus.UNAUTHORIZED);
        }

        String rawToken = token.startsWith("Bearer ") ? token.substring(7).trim() : token.trim();

        try {
            return Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(rawToken)
                    .getPayload();
        } catch (ExpiredJwtException ex) {
            throw new DomainException("TOKEN_EXPIRED", "O token fornecido expirou.", HttpStatus.UNAUTHORIZED);
        } catch (JwtException ex) {
            throw new DomainException("INVALID_TOKEN", "O token fornecido e invalido ou corrompido.", HttpStatus.UNAUTHORIZED);
        }
    }
}
