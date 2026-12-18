package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.util.Cpf;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Casos compartilhados com o painel do Delegado: contracts/cpf-casos.json. */
public class CpfTest {

    private static final Path CONTRATO_CPF = Path.of("..", "contracts", "cpf-casos.json");

    private static Stream<String> casos(String grupo) throws IOException {
        JsonNode lista = new ObjectMapper().readTree(CONTRATO_CPF.toFile()).get(grupo);
        return StreamSupport.stream(lista.spliterator(), false).map(JsonNode::asText);
    }

    static Stream<String> cpfsValidos() throws IOException {
        return casos("validos");
    }

    static Stream<String> cpfsInvalidos() throws IOException {
        return casos("invalidos");
    }

    @ParameterizedTest(name = "\"{0}\" e valido")
    @MethodSource("cpfsValidos")
    void aceitaCpfsValidosDoContrato(String cpf) {
        assertTrue(Cpf.isValido(cpf));
    }

    @ParameterizedTest(name = "\"{0}\" e invalido")
    @MethodSource("cpfsInvalidos")
    void recusaCpfsInvalidosDoContrato(String cpf) {
        assertFalse(Cpf.isValido(cpf));
    }

    @Test
    @DisplayName("CPF nulo e invalido")
    void recusaCpfNulo() {
        assertFalse(Cpf.isValido(null));
    }
}
