package br.gov.sp.cpma;

import br.gov.sp.cpma.api.controller.RegistroTrabalhoController;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.api.security.SecurityConfig;
import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.PenaRepository;
import br.gov.sp.cpma.domain.service.RegistroTrabalhoService;
import br.gov.sp.cpma.domain.service.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A sessao do apenado no Totem so le os proprios registros de trabalho. */
@WebMvcTest(RegistroTrabalhoController.class)
@Import({SecurityConfig.class, TokenService.class})
public class SessaoApenadoSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TokenService tokenService;

    @MockBean
    private RegistroTrabalhoService registroTrabalhoService;

    @MockBean
    private PenaRepository penaRepository;

    private String tokenApenado;

    @BeforeEach
    void setUp() {
        tokenApenado = tokenService.gerarTokenSessaoApenado(7L, "Carlos Silva", "APN-001");
        when(penaRepository.findById(5L)).thenReturn(Optional.of(penaDo(7L)));
        when(penaRepository.findById(6L)).thenReturn(Optional.of(penaDo(8L)));
        when(registroTrabalhoService.listarPorPena(5L)).thenReturn(List.of());
    }

    @Test
    @DisplayName("Le os registros da propria pena")
    void leRegistrosDaPropriaPena() throws Exception {
        mockMvc.perform(get("/registros-trabalho/pena/5").header("Authorization", "Bearer " + tokenApenado))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Nao le os registros da pena de outro apenado")
    void naoLeRegistrosDeOutraPena() throws Exception {
        mockMvc.perform(get("/registros-trabalho/pena/6").header("Authorization", "Bearer " + tokenApenado))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("Sufixo depois do id da propria pena nao passa pelo filtro")
    void sufixoDepoisDaPropriaPenaEBarrado() throws Exception {
        mockMvc.perform(get("/registros-trabalho/pena/5/qualquer").header("Authorization", "Bearer " + tokenApenado))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("Com o prefixo /api/v1 a regra e a mesma")
    void prefixoDaApiTemAMesmaRegra() throws Exception {
        mockMvc.perform(get("/api/v1/registros-trabalho/pena/6").header("Authorization", "Bearer " + tokenApenado))
                .andExpect(status().isForbidden());
        // passa pelo filtro; o 404 e so porque o teste nao tem o context path /api/v1
        mockMvc.perform(get("/api/v1/registros-trabalho/pena/5").header("Authorization", "Bearer " + tokenApenado))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("O apenado nao apaga registro; o administrador apaga, identificado pelo token")
    void soAdministradorExcluiRegistro() throws Exception {
        mockMvc.perform(delete("/registros-trabalho/30").header("Authorization", "Bearer " + tokenApenado))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/registros-trabalho/30"))
                .andExpect(status().isUnauthorized());
        verify(registroTrabalhoService, never()).excluir(any(), any());

        String tokenAdmin = tokenService.gerarTokenAdmin(3L, "52998224725", "Delegacia", 1);
        mockMvc.perform(delete("/registros-trabalho/30").header("Authorization", "Bearer " + tokenAdmin))
                .andExpect(status().isNoContent());
        verify(registroTrabalhoService).excluir(30L, new AdminAutenticado(3L, "Delegacia"));
    }

    @Test
    @DisplayName("Sem token responde 401 AUTH_REQUIRED")
    void semToken() throws Exception {
        mockMvc.perform(get("/registros-trabalho/pena/5"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));
    }

    @Test
    @DisplayName("Token invalido responde 401 INVALID_TOKEN")
    void tokenInvalido() throws Exception {
        mockMvc.perform(get("/registros-trabalho/pena/5").header("Authorization", "Bearer nao-e-um-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    @DisplayName("Preflight OPTIONS passa sem token")
    void preflightPassaSemToken() throws Exception {
        mockMvc.perform(options("/registros-trabalho/pena/5")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk());
    }

    private static Pena penaDo(long idUsuario) {
        Usuario usuario = new Usuario();
        usuario.setIdUsuario(idUsuario);
        Pena pena = new Pena();
        pena.setUsuario(usuario);
        return pena;
    }
}
