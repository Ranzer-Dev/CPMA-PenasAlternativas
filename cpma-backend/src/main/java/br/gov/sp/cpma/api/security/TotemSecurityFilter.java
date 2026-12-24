package br.gov.sp.cpma.api.security;

import br.gov.sp.cpma.domain.entity.MetodoAcesso;
import br.gov.sp.cpma.domain.entity.LogAcessoApenado;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 50)
public class TotemSecurityFilter extends OncePerRequestFilter {

    @Value("${cpma.totem.terminal-key:CPMA-TOTEM-KIOSK-TERMINAL-01-SP-GOV-AUTH-2026}")
    private String terminalKey;

    @Value("${cpma.totem.ip-filter-enabled:true}")
    private boolean ipFilterEnabled;

    @Value("${cpma.totem.allowed-ips:127.0.0.1,0:0:0:0:0:0:0:1,localhost,::1}")
    private String allowedIps;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LogAcessoApenadoRepository logAcessoRepository;

    /** Bloqueios gravados por IP a cada minuto, e quantos IPs no minuto (B71). */
    private static final int REGISTROS_POR_IP = 5;
    private static final int IPS_POR_MINUTO = 100;

    private LimiteDeRegistros limiteDeRegistros = new LimiteDeRegistros(Clock.systemUTC(), REGISTROS_POR_IP, IPS_POR_MINUTO);

    public TotemSecurityFilter() {
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void usarRelogio(Clock relogio) {
        limiteDeRegistros = new LimiteDeRegistros(relogio, REGISTROS_POR_IP, IPS_POR_MINUTO);
    }

    public TotemSecurityFilter(LogAcessoApenadoRepository logAcessoRepository) {
        this.logAcessoRepository = logAcessoRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String subPath = RotaApi.daRequisicao(request);
        if ("OPTIONS".equalsIgnoreCase(request.getMethod()) || !exigeVerificacao(subPath)) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = request.getRemoteAddr(); // o IP da conexao; X-Forwarded-For e do cliente e nao conta (B69)
        if (ipFilterEnabled && !new IpWhitelist(allowedIps).permite(clientIp)) {
            bloquearRede(response, subPath, clientIp);
            return;
        }
        if (isEndpointOperacaoTotem(subPath) && !chaveDeTerminalValida(request.getHeader("X-Totem-Terminal-Key"))) {
            bloquearTerminal(response, clientIp);
            return;
        }
        filterChain.doFilter(request, response);
    }

    /** Caminho vazio (nao deu para saber a rota) e rotas do Totem, exceto as abertas para monitoramento e para o Delegado gerar o codigo. */
    private static boolean exigeVerificacao(String subPath) {
        return (subPath.isEmpty() || subPath.startsWith("/totem"))
                && !subPath.equals("/totem/status")
                && !subPath.equals("/totem/codigo-temporario");
    }

    /**
     * Rotas que so o totem chama. /totem/reconhecer fica fora: quem a usa e o painel, protegido pelo login do
     * Delegado (AdminAuthFilter). Exigir ali a chave do totem quebrava a identificacao assim que a instalacao
     * trocava a chave padrao (B47). O IP continua conferido em exigeVerificacao.
     */
    private static boolean isEndpointOperacaoTotem(String subPath) {
        return subPath.startsWith("/totem/etapa1")
                || subPath.startsWith("/totem/etapa2")
                || subPath.equals("/totem/terminal");
    }

    /** Comparacao em tempo constante; chave ausente nunca vale. */
    private boolean chaveDeTerminalValida(String chave) {
        return chave != null && terminalKey != null
                && MessageDigest.isEqual(chave.getBytes(StandardCharsets.UTF_8), terminalKey.getBytes(StandardCharsets.UTF_8));
    }

    private void bloquearRede(HttpServletResponse response, String subPath, String clientIp) throws IOException {
        registrarLogTentativa(clientIp, MetodoAcesso.REDE_NAO_AUTORIZADA,
                "Acesso bloqueado: IP de rede externa ou Wi-Fi não homologado (" + clientIp + ")");
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        if (subPath.endsWith(".html") || subPath.equals("/totem") || subPath.equals("/totem/")) {
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write(gerarHtmlBloqueioIp(clientIp));
        } else {
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"status\":403,\"error\":\"FORBIDDEN\",\"code\":\"UNAUTHORIZED_NETWORK_IP\",\"mensagem\":\"Acesso bloqueado: Dispositivo conectado em rede não autorizada (Wi-Fi ou IP não homologado).\"}");
        }
    }

    private void bloquearTerminal(HttpServletResponse response, String clientIp) throws IOException {
        registrarLogTentativa(clientIp, MetodoAcesso.TERMINAL_NAO_AUTORIZADO,
                "Acesso bloqueado: Dispositivo sem Chave de Terminal Oficial (X-Totem-Terminal-Key ausente ou inválida). IP: " + clientIp);
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"status\":403,\"error\":\"FORBIDDEN\",\"code\":\"UNAUTHORIZED_TERMINAL_DEVICE\",\"mensagem\":\"Acesso bloqueado: Dispositivo não homologado como Totem oficial da CPMA (Chave de Terminal ausente ou inválida).\"}");
    }

    private void registrarLogTentativa(String ip, MetodoAcesso metodo, String mensagem) {
        if (logAcessoRepository != null && limiteDeRegistros.podeRegistrar(ip)) {
            try {
                LogAcessoApenado log = new LogAcessoApenado();
                log.setMetodo(metodo);
                log.setSucesso(false);
                log.setMensagem(mensagem);
                logAcessoRepository.save(log);
            } catch (Exception ignored) {
            }
        }
    }

    private String gerarHtmlBloqueioIp(String ip) {
        return "<!DOCTYPE html><html lang='pt-BR'><head><meta charset='UTF-8'><title>Acesso Bloqueado - CPMA</title>" +
                "<style>body{background:#0f172a;color:#f8fafc;font-family:sans-serif;display:flex;align-items:center;justify-content:center;height:100vh;margin:0;}" +
                ".card{background:#1e293b;padding:40px;border-radius:12px;border:1px solid #ef4444;text-align:center;max-width:480px;box-shadow:0 10px 25px rgba(0,0,0,0.5);}" +
                "h1{color:#ef4444;font-size:24px;margin-bottom:12px;}p{color:#94a3b8;font-size:14px;line-height:1.6;}" +
                ".badge{background:#450a0a;color:#fca5a5;padding:6px 12px;border-radius:6px;font-size:12px;display:inline-block;margin-top:16px;}</style></head>" +
                "<body><div class='card'><h1>ACESSO BLOQUEADO</h1>" +
                "<p>Este terminal ou rede não está autorizado a acessar o sistema de autoatendimento da CPMA.</p>" +
                "<p>O acesso ao Totem é restrito aos terminais físicos oficiais conectados na rede cabeada homologada.</p>" +
                "<div class='badge'>Origem: " + HtmlUtils.htmlEscape(ip) + " | Tentativa registrada no log de auditoria</div>" +
                "</div></body></html>";
    }
}
