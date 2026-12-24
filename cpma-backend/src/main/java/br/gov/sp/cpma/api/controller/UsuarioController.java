package br.gov.sp.cpma.api.controller;

import br.gov.sp.cpma.api.dto.validation.Edicao;
import jakarta.validation.groups.Default;
import org.springframework.validation.annotation.Validated;
import br.gov.sp.cpma.api.dto.CadastroUsuarioRequest;
import br.gov.sp.cpma.api.dto.UsuarioDoTotemResponse;
import br.gov.sp.cpma.api.dto.UsuarioListaResponse;
import br.gov.sp.cpma.api.dto.UsuarioResponse;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.service.FotoDoApenado;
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
    private final FotoDoApenado fotoDoApenado;

    public UsuarioController(UsuarioService usuarioService, FotoDoApenado fotoDoApenado) {
        this.usuarioService = usuarioService;
        this.fotoDoApenado = fotoDoApenado;
    }

    @PostMapping
    public ResponseEntity<UsuarioResponse> cadastrar(@Valid @RequestBody CadastroUsuarioRequest request) {
        String aviso = conferirFotoNova(request);
        UsuarioResponse response = usuarioService.cadastrar(request);
        response.setAvisoFoto(aviso);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** Foto nova e conferida antes de abrir a transacao do cadastro, que nao espera o servico facial (B46). */
    private String conferirFotoNova(CadastroUsuarioRequest request) {
        String foto = request.getFoto();
        return foto == null || foto.isBlank() ? null : fotoDoApenado.conferir(foto);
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
            @Validated({Default.class, Edicao.class}) @RequestBody CadastroUsuarioRequest request) {
        String aviso = conferirFotoNova(request);
        UsuarioResponse response = usuarioService.atualizar(id, request);
        response.setAvisoFoto(aviso);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> excluir(@PathVariable Long id,
                                        @RequestAttribute(AdminAutenticado.ATRIBUTO) AdminAutenticado admin) {
        usuarioService.excluir(id, admin);
        return ResponseEntity.noContent().build();
    }
}
