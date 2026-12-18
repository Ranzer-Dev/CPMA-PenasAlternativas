package br.gov.sp.cpma;

import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.BiometriaClientService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** O cliente HTTP do servico facial contra um servidor local que segue contracts/facial-compare.json. */
class BiometriaClientContratoTest {

    private static final Path CONTRATO = Path.of("..", "contracts", "facial-compare.json");

    private final ObjectMapper json = new ObjectMapper();
    private final AtomicReference<String> corpoRecebido = new AtomicReference<>();
    private final AtomicReference<String> tipoRecebido = new AtomicReference<>();
    private HttpServer servidor;

    private BiometriaClientService clienteRespondendo(int status, String corpo) throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/compare", troca -> {
            corpoRecebido.set(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            tipoRecebido.set(troca.getRequestMethod() + " " + troca.getRequestHeaders().getFirst("Content-Type"));
            byte[] bytes = corpo.getBytes(StandardCharsets.UTF_8);
            troca.sendResponseHeaders(status, bytes.length);
            troca.getResponseBody().write(bytes);
            troca.close();
        });
        servidor.start();
        return new BiometriaClientService("http://127.0.0.1:" + servidor.getAddress().getPort(), json);
    }

    @AfterEach
    void parar() {
        if (servidor != null) {
            servidor.stop(0);
        }
    }

    @Test
    void enviaOPedidoDoContratoELeMatchEConfidence() throws IOException {
        JsonNode contrato = json.readTree(CONTRATO.toFile());
        JsonNode pedido = contrato.get("pedido");
        BiometriaClientService cliente = clienteRespondendo(200, contrato.get("resposta").toString());

        BiometriaClientService.BiometriaCompareResult resultado = cliente.compararFaces(
                pedido.get("imageA").asText(), pedido.get("imageB").asText(), pedido.get("threshold").asDouble());

        assertEquals(pedido, json.readTree(corpoRecebido.get()));
        assertEquals("POST application/json", tipoRecebido.get());
        assertTrue(resultado.isMatch());
        assertEquals(0.9132, resultado.getConfidence(), 1e-9);
    }

    @Test
    void respostaSemOsCamposNaoConfere() throws IOException {
        BiometriaClientService.BiometriaCompareResult resultado = clienteRespondendo(200, "{}").compararFaces("a", "b", 0.65);

        assertFalse(resultado.isMatch());
        assertEquals(0.0, resultado.getConfidence());
    }

    @Test
    void statusDiferenteDe200EErroDoServico() throws IOException {
        BiometriaClientService cliente = clienteRespondendo(422, "{\"detail\":\"threshold\"}");

        DomainException erro = assertThrows(DomainException.class, () -> cliente.compararFaces("a", "b", 0.0));

        assertEquals("BIOMETRIC_SERVICE_ERROR", erro.getCode());
        assertEquals(HttpStatus.BAD_GATEWAY, erro.getStatus());
        assertTrue(erro.getMessage().endsWith("HTTP 422"));
    }

    @Test
    void respostaQueNaoEJsonEServicoIndisponivel() throws IOException {
        DomainException erro = assertThrows(DomainException.class,
                () -> clienteRespondendo(200, "nao e json").compararFaces("a", "b", 0.65));

        assertEquals("BIOMETRIC_SERVICE_UNAVAILABLE", erro.getCode());
    }
}
