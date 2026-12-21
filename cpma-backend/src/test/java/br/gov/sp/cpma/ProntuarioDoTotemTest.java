package br.gov.sp.cpma;

import br.gov.sp.cpma.api.controller.UsuarioController;
import br.gov.sp.cpma.api.dto.UsuarioResponse;
import br.gov.sp.cpma.api.security.SecurityConfig;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.service.TokenService;
import br.gov.sp.cpma.domain.service.UsuarioService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** B17: o Totem so recebe do apenado o que a tela mostra; o Delegado continua vendo tudo. */
@WebMvcTest(UsuarioController.class)
@Import({SecurityConfig.class, TokenService.class})
class ProntuarioDoTotemTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @MockBean
    private UsuarioService usuarioService;
    @MockBean
    private br.gov.sp.cpma.domain.service.FotoDoApenado fotoDoApenado;

    @BeforeEach
    void apenado() {
        Usuario u = new Usuario();
        u.setIdUsuario(7L);
        u.setNome("Carlos Silva");
        u.setCodigo("1a");
        u.setCpf("52998224725");
        u.setEndereco("Rua A, 100");
        u.setTelefone("15991234567");
        u.setObservacao("anotacao interna do delegado");
        u.setFoto("aGVsbG8=");
        when(usuarioService.buscarPorId(7L)).thenReturn(new UsuarioResponse(u));
    }

    @Test
    @DisplayName("Sessao do apenado: nome, codigo, foto e CPF mascarado; sem endereco, telefone e observacao")
    void sessaoDoApenadoRecebeSoOQueATelaMostra() throws Exception {
        String token = tokenService.gerarTokenSessaoApenado(7L, "Carlos Silva", "1a");

        mockMvc.perform(get("/usuarios/7").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Carlos Silva"))
                .andExpect(jsonPath("$.codigo").value("1a"))
                .andExpect(jsonPath("$.foto").value("aGVsbG8="))
                .andExpect(jsonPath("$.cpf").value("***.982.247-**"))
                .andExpect(jsonPath("$.observacao").doesNotExist())
                .andExpect(jsonPath("$.endereco").doesNotExist())
                .andExpect(jsonPath("$.telefone").doesNotExist());
    }

    @Test
    @DisplayName("Delegado continua recebendo o cadastro inteiro")
    void delegadoRecebeTudo() throws Exception {
        String token = tokenService.gerarTokenAdmin(1L, "12345678909", "Delegado", 1);

        mockMvc.perform(get("/usuarios/7").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cpf").value("52998224725"))
                .andExpect(jsonPath("$.observacao").value("anotacao interna do delegado"));
    }
}
