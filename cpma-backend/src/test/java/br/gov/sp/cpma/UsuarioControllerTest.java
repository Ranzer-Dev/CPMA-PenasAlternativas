package br.gov.sp.cpma;

import br.gov.sp.cpma.api.controller.UsuarioController;
import br.gov.sp.cpma.api.dto.CadastroUsuarioRequest;
import br.gov.sp.cpma.api.dto.UsuarioResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.exception.GlobalExceptionHandler;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.service.FotoDoApenado;
import br.gov.sp.cpma.domain.service.UsuarioService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UsuarioController.class)
@Import(GlobalExceptionHandler.class)
public class UsuarioControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private UsuarioService usuarioService;

    @MockBean
    private FotoDoApenado fotoDoApenado;

    @Test
    @DisplayName("Deve cadastrar apenado com sucesso retornando status 201")
    void deveCadastrarApenadoComSucesso() throws Exception {
        CadastroUsuarioRequest request = new CadastroUsuarioRequest();
        request.setNome("Carlos Alberto da Silva");
        request.setCpf("52998224725");
        request.setCodigo("APN-001");
        request.setAdminId(1L);

        Usuario entity = new Usuario();
        entity.setIdUsuario(1L);
        entity.setNome(request.getNome());
        entity.setCpf(request.getCpf());
        entity.setCodigo(request.getCodigo());

        UsuarioResponse response = new UsuarioResponse(entity);
        when(usuarioService.cadastrar(any(CadastroUsuarioRequest.class))).thenReturn(response);

        mockMvc.perform(post("/usuarios")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idUsuario").value(1L))
                .andExpect(jsonPath("$.nome").value("Carlos Alberto da Silva"))
                .andExpect(jsonPath("$.cpf").value("52998224725"))
                .andExpect(jsonPath("$.codigo").value("APN-001"));
    }

    @Test
    @DisplayName("Deve rejeitar requisicao com campos obrigatorios vazios retornando 422 e detalhes dos campos")
    void deveRejeitarCamposObrigatoriosVazios() throws Exception {
        CadastroUsuarioRequest requestInvalido = new CadastroUsuarioRequest();

        mockMvc.perform(post("/usuarios")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestInvalido)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    @DisplayName("Deve retornar conflito 409 quando o CPF ja estiver cadastrado")
    void deveRetornarConflitoCpfDuplicado() throws Exception {
        CadastroUsuarioRequest request = new CadastroUsuarioRequest();
        request.setNome("Carlos Alberto da Silva");
        request.setCpf("52998224725");
        request.setCodigo("APN-001");
        request.setAdminId(1L);

        when(usuarioService.cadastrar(any(CadastroUsuarioRequest.class)))
                .thenThrow(new DomainException("CPF_ALREADY_EXISTS", "Ja existe um apenado cadastrado com este CPF.", HttpStatus.CONFLICT));

        mockMvc.perform(post("/usuarios")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CPF_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("Deve retornar 404 quando usuario nao for encontrado por ID")
    void deveRetornar404UsuarioNaoEncontrado() throws Exception {
        when(usuarioService.buscarPorId(999L))
                .thenThrow(new DomainException("USUARIO_NOT_FOUND", "Apenado nao encontrado", HttpStatus.NOT_FOUND));

        mockMvc.perform(get("/usuarios/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USUARIO_NOT_FOUND"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("Deve excluir apenado com sucesso retornando status 204")
    void deveExcluirApenadoComSucesso() throws Exception {
        doNothing().when(usuarioService).excluir(1L, new AdminAutenticado(1L, "a"));

        mockMvc.perform(delete("/usuarios/1").requestAttr(AdminAutenticado.ATRIBUTO, new AdminAutenticado(1L, "a")))
                .andExpect(status().isNoContent());

        verify(usuarioService).excluir(1L, new AdminAutenticado(1L, "a"));
    }

    @Test
    @DisplayName("CPF com digito verificador errado e recusado na entrada")
    void deveRecusarCpfComDigitoVerificadorErrado() throws Exception {
        CadastroUsuarioRequest request = new CadastroUsuarioRequest();
        request.setNome("Carlos Alberto da Silva");
        request.setCpf("529.982.247-26");
        request.setCodigo("APN-001");
        request.setAdminId(1L);

        mockMvc.perform(post("/usuarios")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field").value("cpf"));
    }

    @Test
    @DisplayName("B46: foto nova e conferida antes de gravar; com o servico facial fora, grava e avisa")
    void fotoConferidaAntesDeGravar() throws Exception {
        CadastroUsuarioRequest request = new CadastroUsuarioRequest();
        request.setNome("Carlos");
        request.setCpf("52998224725");
        request.setCodigo("1a");
        request.setAdminId(1L);
        request.setFoto("data:image/jpeg;base64,QUFB");
        Usuario entity = new Usuario();
        entity.setIdUsuario(1L);
        when(usuarioService.cadastrar(any(CadastroUsuarioRequest.class))).thenReturn(new UsuarioResponse(entity));
        when(fotoDoApenado.conferir("data:image/jpeg;base64,QUFB")).thenReturn("Servico facial fora do ar");

        mockMvc.perform(post("/usuarios").contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.avisoFoto").value("Servico facial fora do ar"));
    }

    @Test
    @DisplayName("B46: foto recusada nao chega a gravar")
    void fotoRecusadaNaoGrava() throws Exception {
        CadastroUsuarioRequest request = new CadastroUsuarioRequest();
        request.setNome("Carlos");
        request.setCpf("52998224725");
        request.setCodigo("1a");
        request.setAdminId(1L);
        request.setVersao(0);
        request.setFoto("sem rosto");
        when(fotoDoApenado.conferir("sem rosto"))
                .thenThrow(new DomainException("PHOTO_NO_FACE", "Nenhum rosto", HttpStatus.UNPROCESSABLE_ENTITY));

        mockMvc.perform(put("/usuarios/1").contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PHOTO_NO_FACE"));
        org.mockito.Mockito.verifyNoInteractions(usuarioService);
    }

    @Test
    @DisplayName("Sem foto nova, nada e conferido nem avisado")
    void semFotoNaoConfere() throws Exception {
        CadastroUsuarioRequest request = new CadastroUsuarioRequest();
        request.setNome("Carlos");
        request.setCpf("52998224725");
        request.setCodigo("1a");
        request.setAdminId(1L);
        request.setVersao(0);
        Usuario entity = new Usuario();
        entity.setIdUsuario(1L);
        when(usuarioService.atualizar(org.mockito.ArgumentMatchers.eq(1L), any(CadastroUsuarioRequest.class))).thenReturn(new UsuarioResponse(entity));

        mockMvc.perform(put("/usuarios/1").contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avisoFoto").doesNotExist());
        org.mockito.Mockito.verifyNoInteractions(fotoDoApenado);
    }
}
