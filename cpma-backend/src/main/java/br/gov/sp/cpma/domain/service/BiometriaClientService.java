package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.api.exception.DomainException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@Service
public class BiometriaClientService {

    private static final Logger log = LoggerFactory.getLogger(BiometriaClientService.class);

    private final String facialServiceUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    /** O servico facial respondeu 400: a imagem nao pode ser lida. */
    public static final String FOTO_ILEGIVEL = "BIOMETRIC_PHOTO_INVALID";

    public BiometriaClientService(
            @Value("${cpma.facial.service.url:http://127.0.0.1:8001}") String facialServiceUrl,
            ObjectMapper objectMapper) {
        this.facialServiceUrl = facialServiceUrl;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    public BiometriaCompareResult compararFaces(String imagemABase64, String imagemBBase64, double threshold) {
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("imageA", imagemABase64);
            payload.put("imageB", imagemBBase64);
            payload.put("threshold", threshold);

            String requestBody = objectMapper.writeValueAsString(payload);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(facialServiceUrl + "/compare"))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 400) {
                // o servico nao leu uma das imagens: na identificacao 1:N, so essa foto e pulada (B11)
                throw new DomainException(FOTO_ILEGIVEL,
                        "O servico facial nao conseguiu ler uma das imagens.", HttpStatus.UNPROCESSABLE_ENTITY);
            }
            if (response.statusCode() == 503) {
                // sem o modelo de reconhecimento o servico recusa com 503 (B21)
                log.warn("Servico facial sem reconhecimento: HTTP 503");
                throw new DomainException(
                        "BIOMETRIC_SERVICE_UNAVAILABLE",
                        "O servico local de biometria facial nao esta disponivel ou nao respondeu.",
                        HttpStatus.SERVICE_UNAVAILABLE
                );
            }
            if (response.statusCode() != 200) {
                log.warn("Servico facial respondeu HTTP {}", response.statusCode());
                throw new DomainException(
                        "BIOMETRIC_SERVICE_ERROR",
                        "Falha ao processar comparacao facial no servico biometrico: HTTP " + response.statusCode(),
                        HttpStatus.BAD_GATEWAY
                );
            }

            JsonNode root = objectMapper.readTree(response.body());
            boolean match = root.path("match").asBoolean(false);
            double confidence = root.path("confidence").asDouble(0.0);

            return new BiometriaCompareResult(match, confidence);
        } catch (DomainException e) {
            throw e;
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt(); // quem chamou ainda precisa saber que foi interrompido (B68)
            }
            log.warn("Servico facial nao respondeu em {}", facialServiceUrl, e);
            throw new DomainException(
                    "BIOMETRIC_SERVICE_UNAVAILABLE",
                    "O servico local de biometria facial nao esta disponivel ou nao respondeu.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }

    /** O que POST /verificar-rosto disse da foto do cadastro (B46). */
    public enum RostoNaFoto { COM_ROSTO, SEM_ROSTO, ILEGIVEL, NAO_VERIFICADO }

    /** Nunca lanca: servico fora, sem detector (503) ou resposta estranha viram NAO_VERIFICADO. */
    public RostoNaFoto verificarRosto(String fotoBase64) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(facialServiceUrl + "/verificar-rosto"))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(Map.of("image", fotoBase64))))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 400) {
                return RostoNaFoto.ILEGIVEL;
            }
            if (response.statusCode() != 200) {
                log.warn("Servico facial nao verificou a foto: HTTP {}", response.statusCode());
                return RostoNaFoto.NAO_VERIFICADO;
            }
            JsonNode rostos = objectMapper.readTree(response.body()).path("rostos");
            if (!rostos.isInt()) {
                return RostoNaFoto.NAO_VERIFICADO;
            }
            return rostos.asInt() > 0 ? RostoNaFoto.COM_ROSTO : RostoNaFoto.SEM_ROSTO;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return RostoNaFoto.NAO_VERIFICADO;
        } catch (Exception e) {
            log.warn("Servico facial nao respondeu em {} ao verificar a foto", facialServiceUrl);
            return RostoNaFoto.NAO_VERIFICADO;
        }
    }

    public static class BiometriaCompareResult {
        private final boolean match;
        private final double confidence;

        public BiometriaCompareResult(boolean match, double confidence) {
            this.match = match;
            this.confidence = confidence;
        }

        public boolean isMatch() {
            return match;
        }

        public double getConfidence() {
            return confidence;
        }
    }
}
