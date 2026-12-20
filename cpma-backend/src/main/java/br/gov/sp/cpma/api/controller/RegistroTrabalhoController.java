package br.gov.sp.cpma.api.controller;

import br.gov.sp.cpma.api.dto.CadastroRegistroTrabalhoRequest;
import br.gov.sp.cpma.api.dto.RegistroLancadoResponse;
import br.gov.sp.cpma.api.dto.RegistroTrabalhoResponse;
import br.gov.sp.cpma.api.dto.ResumoCumprimentoResponse;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.service.RegistroTrabalhoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/registros-trabalho")
public class RegistroTrabalhoController {

    private final RegistroTrabalhoService registroService;

    public RegistroTrabalhoController(RegistroTrabalhoService registroService) {
        this.registroService = registroService;
    }

    @PostMapping
    public ResponseEntity<RegistroLancadoResponse> registrar(@Valid @RequestBody CadastroRegistroTrabalhoRequest req) {
        RegistroLancadoResponse res = registroService.registrar(req);
        return ResponseEntity.status(HttpStatus.CREATED).body(res);
    }

    @DeleteMapping("/{id:\\d+}")
    public ResponseEntity<Void> excluir(@PathVariable Long id,
                                        @RequestAttribute(AdminAutenticado.ATRIBUTO) AdminAutenticado admin) {
        registroService.excluir(id, admin);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/pena/{penaId}")
    public ResponseEntity<List<RegistroTrabalhoResponse>> listarPorPena(@PathVariable Long penaId) {
        return ResponseEntity.ok(registroService.listarPorPena(penaId));
    }

    @GetMapping("/pena/{penaId}/mes/{ano}/{mes}")
    public ResponseEntity<List<RegistroTrabalhoResponse>> listarPorPenaEMes(
            @PathVariable Long penaId,
            @PathVariable int ano,
            @PathVariable int mes) {
        return ResponseEntity.ok(registroService.listarPorPenaEMes(penaId, ano, mes));
    }

    @GetMapping("/pena/{penaId}/resumo")
    public ResponseEntity<ResumoCumprimentoResponse> obterResumo(@PathVariable Long penaId) {
        return ResponseEntity.ok(registroService.obterResumo(penaId));
    }
}
