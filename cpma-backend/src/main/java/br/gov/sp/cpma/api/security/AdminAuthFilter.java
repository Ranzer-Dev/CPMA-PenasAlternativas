package br.gov.sp.cpma.api.security;

import br.gov.sp.cpma.domain.service.TokenService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public class AdminAuthFilter extends OncePerRequestFilter {

    private final TokenService tokenService;
    private final PoliticaAcessoApenado politicaApenado;
    private final IpWhitelist redeDoPainel;

    public AdminAuthFilter(TokenService tokenService, PoliticaAcessoApenado politicaApenado, IpWhitelist redeDoPainel) {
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

        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || authHeader.isBlank()) {
            enviarRespostaErro(response, HttpServletResponse.SC_UNAUTHORIZED, "AUTH_REQUIRED",
                    "Acesso negado: Autenticação obrigatória (Token ausente).");
            return;
        }

        Claims claims;
        try {
            claims = tokenService.validarToken(authHeader);
        } catch (Exception ex) {
            enviarRespostaErro(response, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_TOKEN",
                    "Token inválido ou expirado: " + ex.getMessage());
            return;
        }

        String type = claims.get("type", String.class);
        if ("ADMIN".equals(type)) {
            if (!redeDoPainel.permite(request.getRemoteAddr())) {
                PainelNaRedeFilter.recusar(response);
                return;
            }
            request.setAttribute(AdminAutenticado.ATRIBUTO,
                    new AdminAutenticado(Long.valueOf(claims.getSubject()), claims.get("nome", String.class)));
        }
        if ("ADMIN".equals(type) || ("APENADO_SESSION".equals(type) && apenadoPodeAcessar(request, claims))) {
            filterChain.doFilter(request, response);
        } else if ("APENADO_SESSION".equals(type)) {
            enviarRespostaErro(response, HttpServletResponse.SC_FORBIDDEN, "ACCESS_DENIED",
                    "Acesso negado: Sessão de Totem limitada exclusivamente aos dados do próprio apenado.");
        } else {
            enviarRespostaErro(response, HttpServletResponse.SC_FORBIDDEN, "FORBIDDEN",
                    "Perfil de acesso não autorizado.");
        }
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
