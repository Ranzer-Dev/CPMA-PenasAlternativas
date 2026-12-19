package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.util.CalculadoraExecucaoPenal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.LocalTime;
import java.io.IOException;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;

public class CalculadoraExecucaoPenalTest {

    @ParameterizedTest
    @CsvSource({
            "0, 0.0",
            "-10, 0.0",
            "15, 0.25",
            "30, 0.50",
            "45, 0.75",
            "60, 1.00",
            "90, 1.50",
            "120, 2.00",
            "135, 2.25",
            "50, 0.83"
    })
    @DisplayName("Deve converter minutos em horas decimais com precisao")
    void deveConverterMinutosParaHoras(long minutos, double horasEsperadas) {
        double resultado = CalculadoraExecucaoPenal.converterMinutosParaHoras(minutos);
        assertEquals(horasEsperadas, resultado, 0.001);
    }

    @ParameterizedTest
    @CsvSource({
            "0.0, 0",
            "-1.5, 0",
            "0.25, 15",
            "0.50, 30",
            "0.75, 45",
            "1.00, 60",
            "1.50, 90",
            "2.25, 135"
    })
    @DisplayName("Deve converter horas decimais em minutos inteiros")
    void deveConverterHorasParaMinutos(double horas, long minutosEsperados) {
        long resultado = CalculadoraExecucaoPenal.converterHorasParaMinutos(horas);
        assertEquals(minutosEsperados, resultado);
    }

    @ParameterizedTest
    @CsvSource({
            "4.0, false",
            "7.0, false",
            "8.0, false",
            "8.01, true",
            "9.0, true",
            "12.0, true"
    })
    @DisplayName("Deve validar conformidade com limite maximo de 8 horas diarias da LEP")
    void deveValidarLimiteDiarioLep(double horasNoDia, boolean deveExceder) {
        boolean resultado = CalculadoraExecucaoPenal.excedeLimiteDiarioLep(horasNoDia);
        assertEquals(deveExceder, resultado);
    }

    @ParameterizedTest
    @CsvSource({
            "5.0, false",
            "6.9, false",
            "7.0, true",
            "8.0, true",
            "14.0, true"
    })
    @DisplayName("Deve validar conformidade com limite minimo de 7 horas semanais da LEP")
    void deveValidarMinimoSemanalLep(double horasSemanais, boolean deveAtender) {
        boolean resultado = CalculadoraExecucaoPenal.atendeMinimoSemanalLep(horasSemanais);
        assertEquals(deveAtender, resultado);
    }

    @Test
    @DisplayName("Deve calcular saldo restante sem permitir valor negativo")
    void deveCalcularSaldoRestante() {
        assertEquals(50.0, CalculadoraExecucaoPenal.calcularSaldoRestante(100.0, 50.0), 0.001);
        assertEquals(0.0, CalculadoraExecucaoPenal.calcularSaldoRestante(100.0, 100.0), 0.001);
        assertEquals(0.0, CalculadoraExecucaoPenal.calcularSaldoRestante(100.0, 120.0), 0.001);
        assertEquals(0.0, CalculadoraExecucaoPenal.calcularSaldoRestante(0.0, 10.0), 0.001);
        assertEquals(100.0, CalculadoraExecucaoPenal.calcularSaldoRestante(100.0, -5.0), 0.001);
    }

    @Test
    @DisplayName("Deve calcular percentual cumprido com arredondamento preciso")
    void deveCalcularPercentualCumprido() {
        assertEquals(0.0, CalculadoraExecucaoPenal.calcularPercentualCumprido(100.0, 0.0), 0.001);
        assertEquals(50.0, CalculadoraExecucaoPenal.calcularPercentualCumprido(100.0, 50.0), 0.001);
        assertEquals(33.33, CalculadoraExecucaoPenal.calcularPercentualCumprido(150.0, 50.0), 0.001);
        assertEquals(100.0, CalculadoraExecucaoPenal.calcularPercentualCumprido(100.0, 100.0), 0.001);
        assertEquals(100.0, CalculadoraExecucaoPenal.calcularPercentualCumprido(100.0, 110.0), 0.001);
        assertEquals(0.0, CalculadoraExecucaoPenal.calcularPercentualCumprido(0.0, 50.0), 0.001);
    }

    @Test
    @DisplayName("Deve calcular projecao de termino passando corretamente por ano bissexto")
    void deveCalcularProjecaoPassandoPorAnoBissexto() {
        LocalDate dataInicio = LocalDate.of(2024, 1, 15);
        int horasTotais = 140;
        int horasSemanais = 14;

        int dias = CalculadoraExecucaoPenal.calcularDiasNecessarios(horasTotais, horasSemanais);
        assertEquals(70, dias);

        LocalDate termino = CalculadoraExecucaoPenal.calcularDataTerminoEstimada(dataInicio, horasTotais, horasSemanais);
        assertEquals(LocalDate.of(2024, 3, 25), termino);
        assertTrue(dataInicio.isBefore(LocalDate.of(2024, 2, 29)));
        assertTrue(termino.isAfter(LocalDate.of(2024, 2, 29)));
    }

    @Test
    @DisplayName("Deve calcular projecao de termino em ano nao bissexto")
    void deveCalcularProjecaoAnoNaoBissexto() {
        LocalDate dataInicio = LocalDate.of(2025, 1, 15);
        int horasTotais = 140;
        int horasSemanais = 14;

        LocalDate termino = CalculadoraExecucaoPenal.calcularDataTerminoEstimada(dataInicio, horasTotais, horasSemanais);
        assertEquals(LocalDate.of(2025, 3, 26), termino);
    }

    @Test
    @DisplayName("Deve lancar excecao ao calcular estimativa com data nula")
    void deveLancarExcecaoComDataNula() {
        assertThrows(IllegalArgumentException.class, () ->
                CalculadoraExecucaoPenal.calcularDataTerminoEstimada(null, 100, 10));
    }

    @Test
    @DisplayName("Deve recalcular termino compensando horas de faltas justificadas ou nao")
    void deveRecalcularTerminoComFaltas() {
        LocalDate terminoOriginal = LocalDate.of(2026, 6, 1);
        int horasFaltas = 14;
        int horasSemanais = 7;

        LocalDate novoTermino = CalculadoraExecucaoPenal.recalcularTerminoComFaltas(terminoOriginal, horasFaltas, horasSemanais);
        assertEquals(LocalDate.of(2026, 6, 15), novoTermino);

        LocalDate mesmoTermino = CalculadoraExecucaoPenal.recalcularTerminoComFaltas(terminoOriginal, 0, 7);
        assertEquals(terminoOriginal, mesmoTermino);
    }

    @Test
    @DisplayName("Deve lancar excecao ao recalcular termino com data original nula")
    void deveLancarExcecaoAoRecalcularTerminoComDataNula() {
        assertThrows(IllegalArgumentException.class, () ->
                CalculadoraExecucaoPenal.recalcularTerminoComFaltas(null, 10, 7));
    }

    // ---- Contrato compartilhado com o painel do Delegado: contracts/horas-turnos.json ----

    private static final Path CONTRATO_HORAS = Path.of("..", "contracts", "horas-turnos.json");

    static Stream<JsonNode> casosDoContratoDeHoras() throws IOException {
        JsonNode casos = new ObjectMapper().readTree(CONTRATO_HORAS.toFile()).get("casos");
        return StreamSupport.stream(casos.spliterator(), false);
    }

    private static LocalTime horario(JsonNode caso, String campo) {
        JsonNode valor = caso.get(campo);
        return valor == null || valor.isNull() ? null : LocalTime.parse(valor.asText());
    }

    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("casosDoContratoDeHoras")
    @DisplayName("Horas do dia seguem o contrato da soma dos turnos")
    void horasDoDiaSeguemOContrato(JsonNode caso) {
        double horas = CalculadoraExecucaoPenal.calcularHorasPorTurnos(
                horario(caso, "inicio"), horario(caso, "almoco"), horario(caso, "volta"), horario(caso, "saida"));

        assertEquals(caso.get("horas").asDouble(), horas, 0.0001, caso.get("nome").asText());
    }

    @Test
    @DisplayName("Dias necessarios: qualquer hora positiva conta; zero ou negativo da zero dias")
    void diasNecessariosNosLimites() {
        assertEquals(1, CalculadoraExecucaoPenal.calcularDiasNecessarios(1, 7));
        assertEquals(0, CalculadoraExecucaoPenal.calcularDiasNecessarios(0, 7));
        assertEquals(0, CalculadoraExecucaoPenal.calcularDiasNecessarios(10, 0));
        assertEquals(0, CalculadoraExecucaoPenal.calcularDiasNecessarios(-5, 7));
    }

    @Test
    @DisplayName("Estimativa em meses considera 4 semanas por mes")
    void estimativaEmMeses() {
        assertEquals(5.0, CalculadoraExecucaoPenal.estimarMeses(200, 10), 0.0001);
        assertEquals(100 / 32.0, CalculadoraExecucaoPenal.estimarMeses(100, 8), 0.0001);
    }
}
