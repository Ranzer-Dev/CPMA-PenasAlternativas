package br.gov.sp.cpma;

import br.gov.sp.cpma.api.controller.TotemController;
import br.gov.sp.cpma.api.dto.*;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.exception.GlobalExceptionHandler;
import br.gov.sp.cpma.domain.service.SaudeDoBanco;
import br.gov.sp.cpma.domain.service.TotemService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TotemController.class)
@Import(GlobalExceptionHandler.class)
@TotemDeTeste
public class TotemControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private TotemService totemService;

    @MockBean
    private SaudeDoBanco saudeDoBanco;

    private static final String CHAVE_TERMINAL = TotemDeTeste.CHAVE;

    @Test
    @DisplayName("Deve gerar codigo temporario para apenado retornando 201")
    void deveGerarCodigoTemporarioComSucesso() throws Exception {
        GerarCodigoAcessoRequest request = new GerarCodigoAcessoRequest(10L, 1L, 30);

        CodigoAcessoResponse response = new CodigoAcessoResponse(
                "847392",
                10L,
                "Jose Pereira",
                Instant.now(),
                Instant.now().plus(Duration.ofMinutes(30)),
                "ATIVO"
        );
        when(totemService.gerarCodigoAcesso(any(GerarCodigoAcessoRequest.class))).thenReturn(response);

        mockMvc.perform(post("/totem/codigo-temporario")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.codigo").value("847392"))
                .andExpect(jsonPath("$.usuarioId").value(10L))
                .andExpect(jsonPath("$.usuarioNome").value("Jose Pereira"))
                .andExpect(jsonPath("$.status").value("ATIVO"));
    }

    @Test
    // B98 (L06-11): esta fatia nao carrega o AdminAuthFilter, entao nenhum token e conferido aqui;
    // a exigencia do token do Delegado e provada em ReconhecimentoFacialSecurityTest.
    @DisplayName("Reconhecer devolve 200 com o resultado do servico (o token e conferido em ReconhecimentoFacialSecurityTest)")
    void reconhecerDevolveOResultadoDoServico() throws Exception {
        ReconhecimentoFacialRequest request = new ReconhecimentoFacialRequest("base64_capturada_valida");

        ReconhecimentoFacialResponse response = new ReconhecimentoFacialResponse(
                true,
                "Apenado reconhecido com sucesso!",
                10L,
                "Jose Pereira",
                "APN-010",
                0.89
        );

        when(totemService.processarReconhecimentoFacial(any(ReconhecimentoFacialRequest.class)))
                .thenReturn(response);

        mockMvc.perform(post("/totem/reconhecer")
                        .header("X-Totem-Terminal-Key", CHAVE_TERMINAL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sucesso").value(true))
                .andExpect(jsonPath("$.usuarioNome").value("Jose Pereira"))
                .andExpect(jsonPath("$.confidence").value(0.89));
    }

    @Test
    @DisplayName("Deve retornar status UP e identificacao do servico em GET /totem/status")
    void deveRetornarStatusDoTotemComSucesso() throws Exception {
        when(saudeDoBanco.responde()).thenReturn(true);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/totem/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("cpma-backend"));
    }

    @Test
    @DisplayName("B61: banco que nao responde faz o status responder 503 DATABASE_UNAVAILABLE")
    void statusComBancoFora() throws Exception {
        when(saudeDoBanco.responde()).thenReturn(false);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/totem/status"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DATABASE_UNAVAILABLE"));
    }

    @Test
    @DisplayName("Codigo longo demais e recusado com 422 nas duas etapas, sem chegar ao servico")
    void recusaCodigoLongoDemais() throws Exception {
        String longo = "9".repeat(300);
        for (String rota : new String[] {"/totem/etapa1/validar-codigo", "/totem/etapa2/validar-biometria"}) {
            mockMvc.perform(post(rota)
                            .header("X-Totem-Terminal-Key", CHAVE_TERMINAL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"codigo\":\"" + longo + "\",\"fotoCapturadaBase64\":\"x\"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.errors[0].field").value("codigo"));
        }
        org.mockito.Mockito.verifyNoInteractions(totemService);
    }
}
