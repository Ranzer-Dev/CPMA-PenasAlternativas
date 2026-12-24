package br.gov.sp.cpma;

import br.gov.sp.cpma.api.security.PoliticaAcessoApenado;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

public class PoliticaAcessoApenadoTest {

    private static final long APENADO = 7L;

    /** Pena 5 e do apenado 7; pena 6 e de outro apenado; pena 9 nao tem apenado; as demais nao existem. */
    private final PoliticaAcessoApenado politica = new PoliticaAcessoApenado(
            penaId -> Optional.ofNullable(Map.of(5L, 7L, 6L, 8L).get(penaId)));

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({
            // dados cadastrais e lista de penas do proprio apenado
            "GET,  /usuarios/7,                          true",
            "GET,  /usuarios/8,                          false",
            "GET,  /usuarios/99999999999999999999,       false",
            "GET,  /penas/usuario/7,                     true",
            "GET,  /penas/usuario/8,                     false",
            // resumo da propria pena
            "GET,  /penas/5/resumo,                      true",
            "GET,  /penas/6/resumo,                      false",
            "GET,  /penas/9/resumo,                      false",
            "GET,  /penas/404/resumo,                    false",
            // registros de trabalho da propria pena
            "GET,  /registros-trabalho/pena/5,           true",
            "GET,  /registros-trabalho/pena/5/mes/2026/3, false",
            "GET,  /registros-trabalho/pena/5/resumo,    false",
            "GET,  /registros-trabalho/pena/6,           false",
            "GET,  /registros-trabalho/pena/abc,         false",
            "GET,  /registros-trabalho/pena/,            false",
            // so leitura
            "PUT,  /usuarios/7,                          false",
            "POST, /registros-trabalho/pena/5,           false",
            "get,  /usuarios/7,                          true",
            // demais rotas nunca
            "GET,  /penas/5,                             false",
            "GET,  /penas,                               false",
            "GET,  /usuarios,                            false",
            "GET,  /instituicoes,                        false",
            "GET,  /auditoria/logs,                      false"
    })
    void liberaSoLeituraDosPropriosDados(String metodo, String rota, boolean esperado) {
        assertEquals(esperado, politica.permite(metodo, rota, APENADO));
    }

    @Test
    @DisplayName("Sem id de usuario no token nada e liberado")
    void semUsuarioNadaELiberado() {
        assertFalse(politica.permite("GET", "/usuarios/7", null));
    }

    @Test
    @DisplayName("A rota inteira precisa casar: sufixos depois do id da propria pena nao passam")
    void rotaPrecisaCasarInteira() {
        assertFalse(politica.permite("GET", "/registros-trabalho/pena/5/../../../usuarios/8", APENADO));
        assertFalse(politica.permite("GET", "/registros-trabalho/pena/5/qualquer", APENADO));
        assertFalse(politica.permite("GET", "/penas/5/x/resumo", APENADO));
    }
}
