package br.gov.sp.cpma.api.security;

import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.TokenService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import java.util.function.Function;

public class AdminAuthFilter extends OncePerRequestFilter {

    private final TokenService tokenService;
    private final PoliticaAcessoApenado politicaApenado;
    private final IpWhitelist redeDoPainel;
    /** Versao atual da sessao do administrador; vazio se ele nao existe mais (B16). */
    private final Function<Long, Optional<Integer>> versaoDaSessao;

    public AdminAuthFilter(TokenService tokenService, PoliticaAcessoApenado politicaApenado, IpWhitelist redeDoPainel,
                           Function<Long, Optional<Integer>> versaoDaSessao) {
        this.versaoDaSessao = versaoDaSessao;
        this.tokenService = tokenService;
        this.politicaApenado = politicaApenado;
        this.redeDoPainel = redeDoPainel;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        Claims claims = claimsDoToken(request.getHeader("Authorization"), response);
        if (claims == null) {
            return;
        }

        String type = claims.get("type", String.class);
        if ("ADMIN".equals(type)) {
            if (adminLiberado(request, response, claims)) {
                filterChain.doFilter(request, response);
            }
        } else if ("APENADO_SESSION".equals(type) && apenadoPodeAcessar(request, claims)) {
            filterChain.doFilter(request, response);
        } else {
            recusarPerfil(response, type);
        }
    }

    /** Claims do token do cabecalho Authorization; null se faltou ou nao vale, e a recusa (401) ja foi respondida. */
    private Claims claimsDoToken(String authHeader, HttpServletResponse response) throws IOException {
        if (authHeader == null || authHeader.isBlank()) {
            enviarRespostaErro(response, HttpServletResponse.SC_UNAUTHORIZED, "AUTH_REQUIRED",
                    "Acesso negado: Autenticação obrigatória (Token ausente).");
            return null;
        }
        try {
            return tokenService.validarToken(authHeader);
        } catch (DomainException ex) {
            // TOKEN_EXPIRED ou INVALID_TOKEN, como o TokenService decidiu (B67)
            enviarRespostaErro(response, HttpServletResponse.SC_UNAUTHORIZED, ex.getCode(),
                    "TOKEN_EXPIRED".equals(ex.getCode()) ? "Sessão expirada: entre de novo." : "Token inválido.");
        } catch (RuntimeException ex) {
            enviarRespostaErro(response, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_TOKEN", "Token inválido.");
        }
        return null;
    }

    /** Rede do painel e versao da sessao conferidas; poe o administrador na requisicao. Se recusar, ja respondeu. */
    private boolean adminLiberado(HttpServletRequest request, HttpServletResponse response, Claims claims) throws IOException {
        if (!redeDoPainel.permite(request.getRemoteAddr())) {
            PainelNaRedeFilter.recusar(response);
            return false;
        }
        if (!sessaoDoAdminVale(claims)) {
            enviarRespostaErro(response, HttpServletResponse.SC_UNAUTHORIZED, "SESSION_REVOKED",
                    "Sessão encerrada: a senha mudou ou o administrador foi removido. Faça login novamente.");
            return false;
        }
        request.setAttribute(AdminAutenticado.ATRIBUTO,
                new AdminAutenticado(Long.valueOf(claims.getSubject()), claims.get("nome", String.class)));
        return true;
    }

    private void recusarPerfil(HttpServletResponse response, String type) throws IOException {
        if ("APENADO_SESSION".equals(type)) {
            enviarRespostaErro(response, HttpServletResponse.SC_FORBIDDEN, "ACCESS_DENIED",
                    "Acesso negado: Sessão de Totem limitada exclusivamente aos dados do próprio apenado.");
        } else {
            enviarRespostaErro(response, HttpServletResponse.SC_FORBIDDEN, "FORBIDDEN",
                    "Perfil de acesso não autorizado.");
        }
    }

    /** Token sem versao e de antes da V8 e vale como 0. */
    private boolean sessaoDoAdminVale(Claims claims) {
        Number versao = claims.get("versao", Number.class);
        int doToken = versao != null ? versao.intValue() : 0;
        return versaoDaSessao.apply(Long.valueOf(claims.getSubject()))
                .map(atual -> atual == doToken)
                .orElse(false);
    }

    private boolean apenadoPodeAcessar(HttpServletRequest request, Claims claims) {
        Number usuarioId = claims.get("usuarioId", Number.class);
        return politicaApenado.permite(request.getMethod(), RotaApi.semPrefixo(request.getRequestURI()),
                usuarioId != null ? usuarioId.longValue() : null);
    }

    private void enviarRespostaErro(HttpServletResponse response, int status, String code, String mensagem)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(String.format(
                "{\"status\":%d,\"error\":\"%s\",\"code\":\"%s\",\"mensagem\":\"%s\"}",
                status, status == 401 ? "UNAUTHORIZED" : "FORBIDDEN", code, mensagem
        ));
    }
}
