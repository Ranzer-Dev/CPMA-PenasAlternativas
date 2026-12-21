package br.gov.sp.cpma.api.controller;

import br.gov.sp.cpma.api.dto.CadastroUsuarioRequest;
import br.gov.sp.cpma.api.dto.UsuarioDoTotemResponse;
import br.gov.sp.cpma.api.dto.UsuarioListaResponse;
import br.gov.sp.cpma.api.dto.UsuarioResponse;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.service.UsuarioService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/usuarios")
public class UsuarioController {

    private final UsuarioService usuarioService;

    public UsuarioController(UsuarioService usuarioService) {
        this.usuarioService = usuarioService;
    }

    @PostMapping
    public ResponseEntity<UsuarioResponse> cadastrar(@Valid @RequestBody CadastroUsuarioRequest request) {
        UsuarioResponse response = usuarioService.cadastrar(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<UsuarioListaResponse>> listarTodos() {
        List<UsuarioListaResponse> lista = usuarioService.listarTodos();
        return ResponseEntity.ok(lista);
    }

    /** O Delegado recebe o cadastro inteiro; a sessao do apenado no Totem, so o que o prontuario mostra (B17). */
    @GetMapping("/{id}")
    public ResponseEntity<?> buscarPorId(@PathVariable Long id, HttpServletRequest request) {
        UsuarioResponse response = usuarioService.buscarPorId(id);
        if (request.getAttribute(AdminAutenticado.ATRIBUTO) == null) {
            return ResponseEntity.ok(UsuarioDoTotemResponse.de(response));
        }
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<UsuarioResponse> atualizar(
            @PathVariable Long id,
            @Valid @RequestBody CadastroUsuarioRequest request) {
        UsuarioResponse response = usuarioService.atualizar(id, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> excluir(@PathVariable Long id,
                                        @RequestAttribute(AdminAutenticado.ATRIBUTO) AdminAutenticado admin) {
        usuarioService.excluir(id, admin);
        return ResponseEntity.noContent().build();
    }
}
