package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CodigoAcessoResponse;
import br.gov.sp.cpma.api.dto.EstatisticasAuditoriaDTO;
import br.gov.sp.cpma.api.dto.EstimativaPenaResponse;
import br.gov.sp.cpma.api.dto.GerarCodigoAcessoRequest;
import br.gov.sp.cpma.api.dto.LoginRequest;
import br.gov.sp.cpma.api.dto.LoginResponse;
import br.gov.sp.cpma.api.dto.ReconhecimentoFacialRequest;
import br.gov.sp.cpma.api.dto.TipoInstituicaoResponse;
import br.gov.sp.cpma.api.dto.ValidarBiometriaEtapa2Request;
import br.gov.sp.cpma.api.dto.ValidarCodigoEtapa1Request;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Os DTOs que viraram record mantem o mesmo JSON (nomes, aliases e valores padrao). */
@JsonTest
public class DtoJsonContratoTest {

    @Autowired
    private ObjectMapper mapper;

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("Respostas saem com os mesmos nomes de campo")
    void respostasMantemOsNomes() throws Exception {
        assertCampos(new LoginResponse(1L, "Admin", "52998224725", 2, "jwt"),
                "adminId", "nome", "cpf", "nivelPermissao", "token");
        assertCampos(new EstatisticasAuditoriaDTO(3, 1, 2, 1, 1),
                "totalLogs", "totalSucessos", "totalFalhas", "falhasBiometricas", "falhasCodigo");
        assertCampos(new CodigoAcessoResponse("123456", 7L, "Carlos", LocalDateTime.now(), LocalDateTime.now(), "ATIVO"),
                "codigo", "usuarioId", "usuarioNome", "dataGeracao", "dataExpiracao", "status");
        assertCampos(new EstimativaPenaResponse(5.0, LocalDate.of(2026, 1, 1)),
                "tempoEstimadoMeses", "dataTerminoEstimada");
        assertCampos(new TipoInstituicaoResponse(1L, "Filantropica", LocalDateTime.now()),
                "idTipo", "tipo", "criadoEm");
    }

    @Test
    @DisplayName("Pedidos aceitam os aliases e aplicam os valores padrao de antes")
    void pedidosMantemAliasesEPadroes() throws Exception {
        ValidarCodigoEtapa1Request etapa1 = mapper.readValue("{\"codigoAcesso\":\"123456\"}", ValidarCodigoEtapa1Request.class);
        assertEquals("123456", etapa1.codigo());
        assertEquals("TOTEM_DEFAULT", etapa1.terminalId());

        ValidarBiometriaEtapa2Request etapa2 = mapper.readValue("{\"codigo\":\"1\",\"fotoCapturadaBase64\":\"x\"}", ValidarBiometriaEtapa2Request.class);
        assertEquals(0.65, etapa2.threshold());
        assertEquals("TOTEM_DEFAULT", etapa2.terminalId());

        ReconhecimentoFacialRequest reconhecer = mapper.readValue("{\"fotoBase64\":\"x\",\"threshold\":0}", ReconhecimentoFacialRequest.class);
        assertEquals("x", reconhecer.fotoCapturadaBase64());
        assertEquals(0.70, reconhecer.threshold());

        GerarCodigoAcessoRequest gerar = mapper.readValue("{\"usuarioId\":7,\"adminId\":1,\"minutosValidade\":-5}", GerarCodigoAcessoRequest.class);
        assertEquals(60, gerar.minutosValidade());
    }

    @Test
    @DisplayName("Validacao continua nos componentes do record")
    void validacaoContinua() throws Exception {
        LoginRequest vazio = mapper.readValue("{\"cpf\":\"\"}", LoginRequest.class);

        List<String> campos = validator.validate(vazio).stream()
                .map(v -> v.getPropertyPath().toString()).sorted().toList();

        assertEquals(List.of("cpf", "senha"), campos);
    }

    private void assertCampos(Object dto, String... esperados) throws Exception {
        JsonNode json = mapper.readTree(mapper.writeValueAsString(dto));
        List<String> nomes = StreamSupport.stream(((Iterable<String>) json::fieldNames).spliterator(), false).sorted().toList();
        assertEquals(List.of(esperados).stream().sorted().toList(), nomes);
    }
}
