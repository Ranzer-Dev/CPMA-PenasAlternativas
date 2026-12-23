package br.gov.sp.cpma;

import br.gov.sp.cpma.api.controller.TotemController;
import br.gov.sp.cpma.api.security.TotemSecurityFilter;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import br.gov.sp.cpma.domain.service.TotemService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Filtro do Totem: vale o IP da conexao. X-Forwarded-For e controlado pelo cliente e nao conta, mesmo com a
 * propriedade antiga cpma.security.trust-forwarded-for ligada (B69).
 */
@WebMvcTest(TotemController.class)
@Import(TotemSecurityFilter.class)
@TestPropertySource(properties = {
        "cpma.totem.allowed-ips=127.0.0.0/8",
        "cpma.security.trust-forwarded-for=true"
})
public class TotemSecurityFilterProxyTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private TotemService totemService;

    @MockBean
    private LogAcessoApenadoRepository logAcessoRepository;

    private static RequestPostProcessor vindoDe(String ip) {
        return pedido -> {
            pedido.setRemoteAddr(ip);
            return pedido;
        };
    }

    @Test
    @DisplayName("B69: IP de fora com X-Forwarded-For de um IP liberado continua bloqueado")
    void cabecalhoDeProxyNaoLiberaIpDeFora() throws Exception {
        mockMvc.perform(get("/totem/etapa1/validar-codigo").with(vindoDe("203.0.113.9"))
                        .header("X-Forwarded-For", "127.0.0.1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED_NETWORK_IP"));
    }

    @Test
    @DisplayName("O IP nao e interpretado como HTML na pagina de bloqueio")
    void paginaDeBloqueioEscapaOIp() throws Exception {
        mockMvc.perform(get("/totem/").with(vindoDe("<script>alert(1)</script>")))
                .andExpect(status().isForbidden())
                .andExpect(content().string(not(containsString("<script>"))))
                .andExpect(content().string(containsString("&lt;script&gt;")));
    }

    @Test
    @DisplayName("Nome de host no lugar do IP nao e resolvido para cair numa faixa liberada")
    void nomeDeHostEBloqueado() throws Exception {
        mockMvc.perform(get("/totem/etapa1/validar-codigo").with(vindoDe("localhost")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED_NETWORK_IP"));
    }
}
