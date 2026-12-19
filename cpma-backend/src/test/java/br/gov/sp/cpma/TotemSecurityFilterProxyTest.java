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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Filtro do Totem atras de um proxy: o IP do cliente vem do X-Forwarded-For, que o cliente controla. */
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

    @Test
    @DisplayName("IP vindo do X-Forwarded-For nao e interpretado como HTML na pagina de bloqueio")
    void paginaDeBloqueioEscapaOIp() throws Exception {
        mockMvc.perform(get("/totem/").header("X-Forwarded-For", "<script>alert(1)</script>"))
                .andExpect(status().isForbidden())
                .andExpect(content().string(not(containsString("<script>"))))
                .andExpect(content().string(containsString("&lt;script&gt;")));
    }

    @Test
    @DisplayName("Nome de host no X-Forwarded-For nao e resolvido para cair numa faixa liberada")
    void nomeDeHostNoCabecalhoEBloqueado() throws Exception {
        mockMvc.perform(get("/totem/etapa1/validar-codigo")
                        .header("X-Forwarded-For", "localhost")
                        .header("X-Totem-Terminal-Key", "CPMA-TOTEM-KIOSK-TERMINAL-01-SP-GOV-AUTH-2026"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED_NETWORK_IP"));
    }
}
