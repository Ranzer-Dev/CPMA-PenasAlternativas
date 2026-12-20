package br.gov.sp.cpma.api.controller;

import br.gov.sp.cpma.api.dto.LoginRequest;
import br.gov.sp.cpma.api.dto.LoginResponse;
import br.gov.sp.cpma.api.dto.PrimeiroAcessoRequest;
import br.gov.sp.cpma.api.dto.RedefinirSenhaRequest;
import br.gov.sp.cpma.api.dto.TrocarSenhaRequest;
import br.gov.sp.cpma.domain.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest req) {
        LoginResponse res = authService.login(req);
        return ResponseEntity.ok(res);
    }

    @GetMapping("/primeiro-acesso")
    public Map<String, Boolean> primeiroAcessoPendente() {
        return Map.of("pendente", authService.primeiroAcessoPendente());
    }

    @PostMapping("/primeiro-acesso")
    public ResponseEntity<LoginResponse> primeiroAcesso(@Valid @RequestBody PrimeiroAcessoRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.primeiroAcesso(req));
    }

    @PostMapping("/trocar-senha")
    public ResponseEntity<Map<String, String>> trocarSenha(@Valid @RequestBody TrocarSenhaRequest req) {
        authService.trocarSenha(req);
        return ResponseEntity.ok(Map.of("message", "Senha trocada com sucesso."));
    }

    @PostMapping("/redefinir-senha")
    public ResponseEntity<Map<String, String>> redefinirSenha(@Valid @RequestBody RedefinirSenhaRequest req) {
        authService.redefinirSenha(req);
        return ResponseEntity.ok(Map.of("message", "Senha redefinida com sucesso."));
    }
}
