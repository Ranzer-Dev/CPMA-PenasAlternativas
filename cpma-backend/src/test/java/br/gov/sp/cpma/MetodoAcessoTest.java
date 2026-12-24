package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.entity.MetodoAcesso;
import br.gov.sp.cpma.domain.entity.converter.BooleanoInteiroConverter;
import br.gov.sp.cpma.domain.entity.converter.MetodoAcessoConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MetodoAcessoTest {

    private final MetodoAcessoConverter metodoConverter = new MetodoAcessoConverter();
    private final BooleanoInteiroConverter booleanoConverter = new BooleanoInteiroConverter();

    @ParameterizedTest(name = "\"{0}\" grava e le de volta, biometrico={1}")
    @CsvSource({
            "2FA_ETAPA1_CODIGO,       false",
            "2FA_ETAPA2_CODIGO,       false",
            "2FA_ETAPA2_BIOMETRIA,    true",
            "2FA_ETAPA2_FALHA_TECNICA, false",
            "RECONHECIMENTO_FACIAL,   true",
            "REDE_NAO_AUTORIZADA,     false",
            "TERMINAL_NAO_AUTORIZADO, false",
            "CODIGO_ACESSO,           false",
            "CODIGO,                  false",
            "FACIAL,                  true"
    })
    void todoCodigoGravadoHistoricamenteFazIdaEVolta(String codigoNoBanco, boolean biometrico) {
        MetodoAcesso metodo = metodoConverter.convertToEntityAttribute(codigoNoBanco);

        assertEquals(codigoNoBanco, metodoConverter.convertToDatabaseColumn(metodo));
        assertEquals(biometrico, metodo.isBiometrico());
    }

    @Test
    @DisplayName("Codigo desconhecido no banco vira DESCONHECIDO, que nao e biometrico (B63)")
    void codigoDesconhecidoViraDesconhecido() {
        assertEquals(MetodoAcesso.DESCONHECIDO, metodoConverter.convertToEntityAttribute("PIN"));
        assertFalse(MetodoAcesso.DESCONHECIDO.isBiometrico());
    }

    @Test
    @DisplayName("Nulo continua nulo nos dois sentidos")
    void nuloContinuaNulo() {
        assertNull(metodoConverter.convertToEntityAttribute(null));
        assertNull(metodoConverter.convertToDatabaseColumn(null));
        assertNull(booleanoConverter.convertToEntityAttribute(null));
        assertNull(booleanoConverter.convertToDatabaseColumn(null));
    }

    @Test
    @DisplayName("Sucesso e gravado como 1/0 e lido como verdadeiro/falso")
    void sucessoGravadoComoInteiro() {
        assertEquals(1, booleanoConverter.convertToDatabaseColumn(true));
        assertEquals(0, booleanoConverter.convertToDatabaseColumn(false));
        assertTrue(booleanoConverter.convertToEntityAttribute(1));
        assertFalse(booleanoConverter.convertToEntityAttribute(0));
    }
}
