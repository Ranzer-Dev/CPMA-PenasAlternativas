package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.service.BiometriaClientService;
import br.gov.sp.cpma.domain.service.BiometriaClientService.RostoNaFoto;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** B46: o que cada resposta de POST /verificar-rosto quer dizer para o cadastro. */
class BiometriaVerificarRostoTest {

    private HttpServer servidor;

    @AfterEach
    void parar() {
        if (servidor != null) servidor.stop(0);
    }

    private BiometriaClientService respondendo(int status, String corpo) throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/verificar-rosto", troca -> {
            byte[] bytes = corpo.getBytes(StandardCharsets.UTF_8);
            troca.sendResponseHeaders(status, bytes.length);
            troca.getResponseBody().write(bytes);
            troca.close();
        });
        servidor.start();
        return new BiometriaClientService("http://127.0.0.1:" + servidor.getAddress().getPort(), new ObjectMapper());
    }

    @ParameterizedTest
    @CsvSource({
            "200, '{\"rostos\":1}', COM_ROSTO",
            "200, '{\"rostos\":2}', COM_ROSTO",
            "200, '{\"rostos\":0}', SEM_ROSTO",
            "400, '{\"detail\":\"x\"}', ILEGIVEL",
            "503, '{\"detail\":\"x\"}', NAO_VERIFICADO",
            "500, '{\"detail\":\"x\"}', NAO_VERIFICADO",
            "200, 'nao e json', NAO_VERIFICADO",
    })
    void respostas(int status, String corpo, RostoNaFoto esperado) throws IOException {
        assertEquals(esperado, respondendo(status, corpo).verificarRosto("aGVsbG8="));
    }

    @Test
    @DisplayName("Servico facial desligado: nao verificado")
    void desligado() {
        assertEquals(RostoNaFoto.NAO_VERIFICADO,
                new BiometriaClientService("http://127.0.0.1:1", new ObjectMapper()).verificarRosto("aGVsbG8="));
    }
}
