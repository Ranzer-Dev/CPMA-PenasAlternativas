package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.LoginRequest;
import br.gov.sp.cpma.api.dto.LoginResponse;
import br.gov.sp.cpma.api.dto.RedefinirSenhaRequest;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.entity.Administrador;
import br.gov.sp.cpma.domain.repository.AdministradorRepository;
import br.gov.sp.cpma.domain.service.AuthService;
import br.gov.sp.cpma.domain.service.TokenService;
import br.gov.sp.cpma.domain.util.PasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AuthServiceTest {

    @Mock
    private AdministradorRepository adminRepository;
    @Mock
    private TokenService tokenService;

    @InjectMocks
    private AuthService authService;

    private Administrador admin;

    @BeforeEach
    void setUp() {
        admin = new Administrador();
        admin.setIdAdmin(1L);
        admin.setNome("Admin");
        admin.setCpf("52998224725");
        admin.setSenha(PasswordHasher.hash("admin123"));
        admin.setNivelPermissao(2);
        admin.setRespostaSecreta(" Azul ");
        lenient().when(adminRepository.findByCpf(anyString())).thenReturn(Optional.empty());
    }

    // ---------- login ----------

    @Test
    @DisplayName("login: CPF com mascara e senha certa devolve o token e os dados do administrador")
    void loginComCpfMascarado() {
        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));
        when(tokenService.gerarTokenAdmin(1L, "52998224725", "Admin", 2)).thenReturn("jwt");

        LoginResponse res = authService.login(login("529.982.247-25", "admin123"));

        assertEquals("jwt", res.getToken());
        assertEquals(1L, res.getAdminId());
        assertEquals("Admin", res.getNome());
        assertEquals("52998224725", res.getCpf());
        assertEquals(2, res.getNivelPermissao());
    }

    @Test
    @DisplayName("login: se o CPF limpo nao existir, tenta o CPF como foi digitado")
    void loginTentaCpfComoDigitado() {
        admin.setCpf("529.982.247-25");
        when(adminRepository.findByCpf("529.982.247-25")).thenReturn(Optional.of(admin));
        when(tokenService.gerarTokenAdmin(anyLong(), anyString(), anyString(), anyInt())).thenReturn("jwt");

        assertEquals("jwt", authService.login(login("529.982.247-25", "admin123")).getToken());
    }

    @Test
    @DisplayName("login: sem nivel de permissao, o token sai com nivel 1 e a resposta com nivel vazio")
    void loginSemNivelUsaUm() {
        admin.setNivelPermissao(null);
        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));
        when(tokenService.gerarTokenAdmin(1L, "52998224725", "Admin", 1)).thenReturn("jwt");

        LoginResponse res = authService.login(login("52998224725", "admin123"));

        assertNull(res.getNivelPermissao());
        assertEquals("jwt", res.getToken());
    }

    @Test
    @DisplayName("login: CPF inexistente e senha errada dao o mesmo erro INVALID_CREDENTIALS (401)")
    void loginRecusaComMesmoErro() {
        DomainException cpfInexistente = assertThrows(DomainException.class,
                () -> authService.login(login("11144477735", "admin123")));

        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));
        DomainException senhaErrada = assertThrows(DomainException.class,
                () -> authService.login(login("52998224725", "errada")));

        for (DomainException ex : new DomainException[]{cpfInexistente, senhaErrada}) {
            assertEquals("INVALID_CREDENTIALS", ex.getCode());
            assertEquals("CPF ou senha incorretos.", ex.getMessage());
            assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        }
        verify(tokenService, never()).gerarTokenAdmin(anyLong(), anyString(), anyString(), anyInt());
    }

    // ---------- redefinirSenha ----------

    @Test
    @DisplayName("redefinirSenha: resposta certa (sem diferenciar maiusculas e espacos) grava o hash da nova senha")
    void redefinirComRespostaCerta() {
        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));

        authService.redefinirSenha(redefinir("529.982.247-25", "azul", "nova-senha"));

        assertEquals(PasswordHasher.hash("nova-senha"), admin.getSenha());
        verify(adminRepository).save(admin);
    }

    @Test
    @DisplayName("redefinirSenha: CPF inexistente responde ADMIN_NOT_FOUND (404)")
    void redefinirCpfInexistente() {
        DomainException ex = assertThrows(DomainException.class,
                () -> authService.redefinirSenha(redefinir("11144477735", "azul", "x")));

        assertEquals("ADMIN_NOT_FOUND", ex.getCode());
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    @DisplayName("redefinirSenha: resposta errada ou sem resposta cadastrada responde INVALID_SECRET_ANSWER e nao grava")
    void redefinirRespostaErrada() {
        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));
        DomainException errada = assertThrows(DomainException.class,
                () -> authService.redefinirSenha(redefinir("52998224725", "verde", "x")));

        admin.setRespostaSecreta(null);
        DomainException semResposta = assertThrows(DomainException.class,
                () -> authService.redefinirSenha(redefinir("52998224725", "azul", "x")));

        assertEquals("INVALID_SECRET_ANSWER", errada.getCode());
        assertEquals("INVALID_SECRET_ANSWER", semResposta.getCode());
        assertEquals(HttpStatus.UNAUTHORIZED, errada.getStatus());
        verify(adminRepository, never()).save(any());
    }

    private static LoginRequest login(String cpf, String senha) {
        LoginRequest req = new LoginRequest();
        req.setCpf(cpf);
        req.setSenha(senha);
        return req;
    }

    private static RedefinirSenhaRequest redefinir(String cpf, String resposta, String novaSenha) {
        RedefinirSenhaRequest req = new RedefinirSenhaRequest();
        req.setCpf(cpf);
        req.setRespostaSecreta(resposta);
        req.setNovaSenha(novaSenha);
        return req;
    }
}
