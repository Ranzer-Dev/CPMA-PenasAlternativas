package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.PenaResponse;
import br.gov.sp.cpma.api.dto.RegistroTrabalhoResponse;
import br.gov.sp.cpma.api.dto.ResumoCumprimentoResponse;
import br.gov.sp.cpma.api.dto.UsuarioDoTotemResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Os campos que o Totem le (contracts/prontuario-apenado.json) sao exatamente os que o backend serializa. */
@JsonTest
class ProntuarioContratoTest {

    private static final Path CONTRATO = Path.of("..", "contracts", "prontuario-apenado.json");

    @Autowired
    private ObjectMapper json;

    @Test
    void camposDoProntuarioBatemComOsDtos() throws IOException {
        JsonNode contrato = json.readTree(CONTRATO.toFile());

        assertEquals(campos(UsuarioDoTotemResponse.class), chaves(contrato.at("/usuario/corpo")));
        assertEquals(campos(PenaResponse.class), chaves(contrato.at("/penas/corpo/0")));
        assertEquals(campos(ResumoCumprimentoResponse.class), chaves(contrato.at("/resumo/corpo")));
        assertEquals(campos(RegistroTrabalhoResponse.class), chaves(contrato.at("/registros/corpo/0")));
    }

    private Set<String> campos(Class<?> tipo) {
        return json.getSerializationConfig().introspect(json.constructType(tipo)).findProperties().stream()
                .filter(BeanPropertyDefinition::couldSerialize)
                .map(BeanPropertyDefinition::getName)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> chaves(JsonNode objeto) {
        Set<String> nomes = new TreeSet<>();
        objeto.fieldNames().forEachRemaining(nomes::add);
        return nomes;
    }
}
