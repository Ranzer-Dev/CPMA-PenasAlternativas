package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.util.Jornada;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Contrato compartilhado com o painel do Delegado: contracts/horas-turnos.json. */
class JornadaTest {

    private static final Path CONTRATO = Path.of("..", "contracts", "horas-turnos.json");

    static Stream<JsonNode> casosDoContrato() throws IOException {
        JsonNode casos = new ObjectMapper().readTree(CONTRATO.toFile()).get("casos");
        return StreamSupport.stream(casos.spliterator(), false);
    }

    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("casosDoContrato")
    @DisplayName("Minutos do dia seguem o contrato da soma dos turnos")
    void minutosSeguemOContrato(JsonNode caso) {
        Jornada jornada = new Jornada(horario(caso, "inicio"), horario(caso, "almoco"), horario(caso, "volta"), horario(caso, "saida"));

        assertEquals(caso.get("minutos").asInt(), jornada.minutos(), caso.get("nome").asText());
    }

    private static LocalTime horario(JsonNode caso, String campo) {
        JsonNode valor = caso.get(campo);
        return valor.isNull() ? null : LocalTime.parse(valor.asText());
    }
}
