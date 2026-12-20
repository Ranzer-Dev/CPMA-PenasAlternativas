package br.gov.sp.cpma.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Login, primeiro acesso e senha (/auth/*) so a partir dos IPs do painel. O token ADMIN tem a mesma regra em
 * {@link AdminAuthFilter}. Vale o IP da conexao: cabecalho de proxy pode ser forjado.
 */
public class PainelNaRedeFilter extends OncePerRequestFilter {

    private final IpWhitelist redeDoPainel;

    public PainelNaRedeFilter(IpWhitelist redeDoPainel) {
        this.redeDoPainel = redeDoPainel;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod()) || redeDoPainel.permite(request.getRemoteAddr())) {
            filterChain.doFilter(request, response);
        } else {
            recusar(response);
        }
    }

    static void recusar(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"status\":403,\"error\":\"FORBIDDEN\",\"code\":\"PAINEL_FORA_DA_REDE\",\"mensagem\":\"O painel só pode ser usado no computador do servidor.\"}");
    }
}
