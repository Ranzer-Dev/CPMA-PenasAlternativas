package br.gov.sp.cpma;

import br.gov.sp.cpma.api.controller.TotemController;
import br.gov.sp.cpma.api.dto.ReconhecimentoFacialResponse;
import br.gov.sp.cpma.api.security.SecurityConfig;
import br.gov.sp.cpma.api.security.TotemSecurityFilter;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import br.gov.sp.cpma.domain.service.TokenService;
import br.gov.sp.cpma.domain.service.SaudeDoBanco;
import br.gov.sp.cpma.domain.service.TotemService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /totem/reconhecer faz a busca 1:N do rosto entre as fotos de todos os
 * apenados. So o Delegado logado (token ADMIN) pode usa-la.
 */
@WebMvcTest(TotemController.class)
@Import({TotemSecurityFilter.class, SecurityConfig.class, TokenService.class})
public class ReconhecimentoFacialSecurityTest {

    private static final String CHAVE_TERMINAL = "CPMA-TOTEM-KIOSK-TERMINAL-01-SP-GOV-AUTH-2026";
    private static final String CORPO = "{\"fotoCapturadaBase64\":\"aW1hZ2Vt\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TokenService tokenService;

    @MockBean
    private TotemService totemService;

    @MockBean
    private SaudeDoBanco saudeDoBanco;

    @MockBean
    private LogAcessoApenadoRepository logAcessoRepository;

    private MockHttpServletRequestBuilder reconhecer() {
        return semChaveDoTerminal().header("X-Totem-Terminal-Key", CHAVE_TERMINAL);
    }

    /** O painel nao conhece a chave do totem: quem o protege e o login do Delegado (B47). */
    private MockHttpServletRequestBuilder semChaveDoTerminal() {
        return post("/totem/reconhecer")
                .with(request -> {
                    request.setRemoteAddr("127.0.0.1");
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(CORPO);
    }

    @Test
    @DisplayName("Reconhecimento facial sem token e recusado com 401")
    void recusaSemToken() throws Exception {
        mockMvc.perform(reconhecer())
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Reconhecimento facial com token do Delegado e aceito")
    void aceitaTokenDoAdministrador() throws Exception {
        when(totemService.processarReconhecimentoFacial(any()))
                .thenReturn(new ReconhecimentoFacialResponse(true, "Apenado identificado", 7L, "Carlos Silva", "APN-001", 0.93));
        String tokenAdmin = tokenService.gerarTokenAdmin(1L, "12345678909", "Delegado", 1);

        mockMvc.perform(reconhecer().header("Authorization", "Bearer " + tokenAdmin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuarioId").value(7));
    }

    @Test
    @DisplayName("Reconhecimento facial com token de sessao do apenado e recusado com 403")
    void recusaTokenDeSessaoDoApenado() throws Exception {
        String tokenApenado = tokenService.gerarTokenSessaoApenado(7L, "Carlos Silva", "APN-001");

        mockMvc.perform(reconhecer().header("Authorization", "Bearer " + tokenApenado))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("B47: com a chave do totem trocada, o Delegado logado ainda identifica pelo painel")
    void delegadoIdentificaSemAChaveDoTotem() throws Exception {
        when(totemService.processarReconhecimentoFacial(any()))
                .thenReturn(new ReconhecimentoFacialResponse(true, "Apenado identificado", 7L, "Carlos Silva", "APN-001", 0.93));
        String tokenAdmin = tokenService.gerarTokenAdmin(1L, "12345678909", "Delegado", 1);

        mockMvc.perform(semChaveDoTerminal().header("Authorization", "Bearer " + tokenAdmin))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("B47: sem a chave e sem login, a identificacao continua recusada")
    void semChaveESemLoginRecusa() throws Exception {
        mockMvc.perform(semChaveDoTerminal())
                .andExpect(status().isUnauthorized());
    }
}
