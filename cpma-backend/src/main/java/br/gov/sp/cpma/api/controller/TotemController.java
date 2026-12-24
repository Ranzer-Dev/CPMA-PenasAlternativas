package br.gov.sp.cpma.api.controller;

import br.gov.sp.cpma.api.dto.*;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.SaudeDoBanco;
import br.gov.sp.cpma.domain.service.TotemService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/totem")
public class TotemController {

    private final TotemService totemService;
    private final SaudeDoBanco saudeDoBanco;

    public TotemController(TotemService totemService, SaudeDoBanco saudeDoBanco) {
        this.totemService = totemService;
        this.saudeDoBanco = saudeDoBanco;
    }

    @GetMapping("/status")
    public ResponseEntity<java.util.Map<String, String>> status() {
        // "UP" so com o banco respondendo; antes era fixo (B61)
        if (!saudeDoBanco.responde()) {
            throw new DomainException("DATABASE_UNAVAILABLE", "O banco de dados nao esta respondendo.", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return ResponseEntity.ok(java.util.Map.of(
                "status", "UP",
                "service", "cpma-backend",
                "database", "PostgreSQL"
        ));
    }

    /**
     * Chegar aqui ja prova IP liberado e chave do terminal certa: o TotemSecurityFilter recusa antes (B61).
     * O "Testar conexao" do totem usa esta rota para dizer se a chave digitada vale.
     */
    @GetMapping("/terminal")
    public java.util.Map<String, Boolean> terminal() {
        return java.util.Map.of("terminalAutorizado", true);
    }

    @PostMapping("/codigo-temporario")
    public ResponseEntity<CodigoAcessoResponse> gerarCodigoAcesso(@Valid @RequestBody GerarCodigoAcessoRequest request) {
        CodigoAcessoResponse response = totemService.gerarCodigoAcesso(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/etapa1/validar-codigo")
    public ResponseEntity<ValidarCodigoEtapa1Response> validarCodigoEtapa1(@Valid @RequestBody ValidarCodigoEtapa1Request request) {
        ValidarCodigoEtapa1Response response = totemService.validarCodigoEtapa1(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/etapa2/validar-biometria")
    public ResponseEntity<ValidarAcessoResponse> validarBiometriaEtapa2(@Valid @RequestBody ValidarBiometriaEtapa2Request request) {
        ValidarAcessoResponse response = totemService.validarBiometriaEtapa2(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/reconhecer")
    public ResponseEntity<ReconhecimentoFacialResponse> reconhecer(
            @Valid @RequestBody ReconhecimentoFacialRequest request) {
        ReconhecimentoFacialResponse response = totemService.processarReconhecimentoFacial(request);
        return ResponseEntity.ok(response);
    }
}
