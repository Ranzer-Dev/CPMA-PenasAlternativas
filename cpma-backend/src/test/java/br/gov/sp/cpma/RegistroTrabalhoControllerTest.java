package br.gov.sp.cpma;

import br.gov.sp.cpma.api.controller.RegistroTrabalhoController;
import br.gov.sp.cpma.api.dto.CadastroRegistroTrabalhoRequest;
import br.gov.sp.cpma.api.dto.RegistroLancadoResponse;
import br.gov.sp.cpma.api.dto.RegistroTrabalhoResponse;
import br.gov.sp.cpma.api.dto.ResumoCumprimentoResponse;
import br.gov.sp.cpma.api.exception.GlobalExceptionHandler;
import br.gov.sp.cpma.domain.entity.Instituicao;
import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.RegistroDeTrabalho;
import br.gov.sp.cpma.domain.service.RegistroTrabalhoService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RegistroTrabalhoController.class)
@Import(GlobalExceptionHandler.class)
public class RegistroTrabalhoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private RegistroTrabalhoService registroService;

    @Test
    @DisplayName("Deve registrar horas de trabalho com sucesso retornando status 201")
    void deveRegistrarHorasDeTrabalhoComSucesso() throws Exception {
        CadastroRegistroTrabalhoRequest request = new CadastroRegistroTrabalhoRequest();
        request.setPenaId(1L);
        request.setDataTrabalho(LocalDate.of(2026, 3, 1));
        request.setAtividades("Manutencao de jardim");

        RegistroDeTrabalho entity = new RegistroDeTrabalho();
        entity.setIdRegistro(50L);
        entity.setDataTrabalho(request.getDataTrabalho());
        entity.setMinutosCumpridos(240);
        entity.setHorarioInicio(LocalTime.of(8, 0));
        entity.setAtividades(request.getAtividades());
        entity.setCriadoEm(Instant.now());

        Pena pena = new Pena();
        pena.setIdPena(1L);
        entity.setPena(pena);

        Instituicao inst = new Instituicao();
        inst.setIdInstituicao(10L);
        inst.setNome("Parque Municipal");
        entity.setInstituicao(inst);

        RegistroLancadoResponse response = new RegistroLancadoResponse(entity, "passou de 8h");
        when(registroService.registrar(any(CadastroRegistroTrabalhoRequest.class))).thenReturn(response);

        mockMvc.perform(post("/registros-trabalho")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idRegistro").value(50))
                .andExpect(jsonPath("$.horasCumpridas").value(4.0))
                .andExpect(jsonPath("$.minutosCumpridos").value(240))
                .andExpect(jsonPath("$.horarioInicio").value("08:00"))
                .andExpect(jsonPath("$.instituicaoNome").value("Parque Municipal"))
                .andExpect(jsonPath("$.aviso").value("passou de 8h"));
    }

    @Test
    @DisplayName("Deve retornar resumo de cumprimento com percentual e status")
    void deveRetornarResumoCumprimento() throws Exception {
        ResumoCumprimentoResponse resumo = new ResumoCumprimentoResponse(1L, 10L, "Carlos", 100, 2400);
        when(registroService.obterResumo(1L)).thenReturn(resumo);

        mockMvc.perform(get("/registros-trabalho/pena/1/resumo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horasTotais").value(100))
                .andExpect(jsonPath("$.horasCumpridas").value(40.0))
                .andExpect(jsonPath("$.horasRestantes").value(60.0))
                .andExpect(jsonPath("$.percentualConcluido").value(40.0))
                .andExpect(jsonPath("$.status").value("EM_CUMPRIMENTO"));
    }

    @Test
    @DisplayName("Deve listar historico de registros de uma pena")
    void deveListarRegistrosPorPena() throws Exception {
        RegistroDeTrabalho r = new RegistroDeTrabalho();
        r.setIdRegistro(1L);
        r.setDataTrabalho(LocalDate.now());
        r.setMinutosCumpridos(150);
        r.setCriadoEm(Instant.now());

        when(registroService.listarPorPena(1L)).thenReturn(List.of(new RegistroTrabalhoResponse(r)));

        mockMvc.perform(get("/registros-trabalho/pena/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].horasCumpridas").value(2.5));
    }

    @Test
    @DisplayName("Data impossivel e recusada com 400, e nao com erro interno")
    void deveRecusarDataImpossivel() throws Exception {
        mockMvc.perform(post("/registros-trabalho")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"penaId\":1,\"dataTrabalho\":\"2026-02-30\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @ParameterizedTest(name = "horario \"{0}\" e recusado")
    @ValueSource(strings = {"8h", "25:00", "08:60", "oito horas", "08:00:30", "08:00:00"})
    @DisplayName("Horario mal formatado ou com segundos (B57: perderia 1 min) e recusado na entrada")
    void deveRecusarHorarioMalFormatado(String horario) throws Exception {
        String corpo = "{\"penaId\":1,\"dataTrabalho\":\"2026-12-01\",\"horarioInicio\":\"" + horario
                + "\",\"horarioSaida\":\"17:00\"}";

        mockMvc.perform(post("/registros-trabalho")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpo))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field").value("horarioInicio"));
    }
}
