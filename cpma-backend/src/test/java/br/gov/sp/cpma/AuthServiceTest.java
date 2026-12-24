package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.LoginRequest;
import br.gov.sp.cpma.api.dto.LoginResponse;
import br.gov.sp.cpma.api.dto.PrimeiroAcessoRequest;
import br.gov.sp.cpma.api.dto.RedefinirSenhaRequest;
import br.gov.sp.cpma.api.dto.TrocarSenhaRequest;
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

    @Mock
    private br.gov.sp.cpma.domain.service.RegistroDeEventos eventos;

    @InjectMocks
    private AuthService authService;

    private Administrador admin;

    @BeforeEach
    void setUp() {
        admin = new Administrador();
        admin.setIdAdmin(1L);
        admin.setNome("Admin");
        admin.setCpf("52998224725");
        admin.setSenha(PasswordHasher.hash("senha-boa"));
        admin.setNivelPermissao(2);
        admin.setRespostaSecreta(" Azul ");
        lenient().when(adminRepository.findByCpf(anyString())).thenReturn(Optional.empty());
    }

    // ---------- login ----------

    @Test
    @DisplayName("login: CPF com mascara e senha certa devolve o token e os dados do administrador")
    void loginComCpfMascarado() {
        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));
        when(tokenService.gerarTokenAdmin(1L, "52998224725", "Admin", 2, 0)).thenReturn("jwt");

        LoginResponse res = authService.login(login("529.982.247-25", "senha-boa"));

        assertEquals("jwt", res.token());
        assertEquals(1L, res.adminId());
        assertEquals("Admin", res.nome());
        assertEquals("52998224725", res.cpf());
        assertEquals(2, res.nivelPermissao());
    }

    @Test
    @DisplayName("login: se o CPF limpo nao existir, tenta o CPF como foi digitado")
    void loginTentaCpfComoDigitado() {
        admin.setCpf("529.982.247-25");
        when(adminRepository.findByCpf("529.982.247-25")).thenReturn(Optional.of(admin));
        when(tokenService.gerarTokenAdmin(anyLong(), anyString(), anyString(), anyInt(), anyInt())).thenReturn("jwt");

        assertEquals("jwt", authService.login(login("529.982.247-25", "senha-boa")).token());
    }

    @Test
    @DisplayName("login: sem nivel de permissao, o token sai com nivel 1 e a resposta com nivel vazio")
    void loginSemNivelUsaUm() {
        admin.setNivelPermissao(null);
        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));
        when(tokenService.gerarTokenAdmin(1L, "52998224725", "Admin", 1, 0)).thenReturn("jwt");

        LoginResponse res = authService.login(login("52998224725", "senha-boa"));

        assertNull(res.nivelPermissao());
        assertEquals("jwt", res.token());
    }

    @Test
    @DisplayName("login: CPF inexistente e senha errada dao o mesmo erro INVALID_CREDENTIALS (401)")
    void loginRecusaComMesmoErro() {
        DomainException cpfInexistente = assertThrows(DomainException.class,
                () -> authService.login(login("11144477735", "senha-boa")));

        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));
        DomainException senhaErrada = assertThrows(DomainException.class,
                () -> authService.login(login("52998224725", "errada")));

        for (DomainException ex : new DomainException[]{cpfInexistente, senhaErrada}) {
            assertEquals("INVALID_CREDENTIALS", ex.getCode());
            assertEquals("CPF ou senha incorretos.", ex.getMessage());
            assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        }
        verify(tokenService, never()).gerarTokenAdmin(anyLong(), anyString(), anyString(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("login: a senha publicada no repositorio nao da token, so manda trocar")
    void loginComSenhaPublica() {
        admin.setSenha(PasswordHasher.hash("admin123"));
        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));

        DomainException ex = assertThrows(DomainException.class, () -> authService.login(login("52998224725", "admin123")));

        assertEquals("SENHA_PADRAO", ex.getCode());
        org.mockito.Mockito.verifyNoInteractions(tokenService);
    }

    @Test
    @DisplayName("cinco erros seguidos bloqueiam o CPF, mesmo com a senha certa depois; outro CPF segue livre")
    void limiteDeTentativas() {
        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));
        for (int i = 0; i < 3; i++) {
            assertEquals("INVALID_CREDENTIALS", assertThrows(DomainException.class, () -> authService.login(login("52998224725", "errada"))).getCode());
        }
        for (int i = 0; i < 2; i++) {
            assertEquals("INVALID_SECRET_ANSWER", assertThrows(DomainException.class, () -> authService.redefinirSenha(redefinir("529.982.247-25", "errada", "nova-senha"))).getCode());
        }

        DomainException ex = assertThrows(DomainException.class, () -> authService.login(login("52998224725", "senha-boa")));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());
        assertEquals("INVALID_CREDENTIALS", assertThrows(DomainException.class, () -> authService.login(login("11144477735", "x"))).getCode());
    }

    // ---------- primeiro acesso e troca ----------

    @Test
    @DisplayName("primeiro acesso: sem nenhum administrador, cria a conta e ja entra")
    void primeiroAcesso() {
        when(adminRepository.count()).thenReturn(0L);
        when(adminRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(tokenService.gerarTokenAdmin(any(), anyString(), anyString(), anyInt(), anyInt())).thenReturn("jwt");

        LoginResponse res = authService.primeiroAcesso(new PrimeiroAcessoRequest("Delegada", "529.982.247-25", "minha-senha", "rua"));

        assertEquals("jwt", res.token());
        assertEquals("52998224725", res.cpf());
    }

    @Test
    @DisplayName("primeiro acesso: com administrador cadastrado responde ADMIN_JA_EXISTE e nao grava")
    void primeiroAcessoSoUmaVez() {
        when(adminRepository.count()).thenReturn(1L);

        DomainException ex = assertThrows(DomainException.class,
                () -> authService.primeiroAcesso(new PrimeiroAcessoRequest("X", "52998224725", "minha-senha", "rua")));

        assertEquals("ADMIN_JA_EXISTE", ex.getCode());
        verify(adminRepository, never()).save(any());
    }

    @Test
    @DisplayName("trocar senha: exige a atual; a nova nao pode ser curta nem a publica; resposta em branco mantem a atual")
    void trocarSenha() {
        when(adminRepository.findByCpf("52998224725")).thenReturn(Optional.of(admin));
        assertEquals("INVALID_CREDENTIALS", assertThrows(DomainException.class,
                () -> authService.trocarSenha(new TrocarSenhaRequest("52998224725", "errada", "nova-senha", null))).getCode());
        for (String fraca : new String[]{"12345", "admin123"}) {
            assertEquals("SENHA_FRACA", assertThrows(DomainException.class,
                    () -> authService.trocarSenha(new TrocarSenhaRequest("52998224725", "senha-boa", fraca, null))).getCode());
        }
        verify(adminRepository, never()).save(any());

        authService.trocarSenha(new TrocarSenhaRequest("52998224725", "senha-boa", "nova-senha", " "));
        assertEquals(PasswordHasher.hash("nova-senha"), admin.getSenha());
        assertEquals(" Azul ", admin.getRespostaSecreta());
        authService.trocarSenha(new TrocarSenhaRequest("52998224725", "nova-senha", "outra-senha", "gato"));
        assertEquals("gato", admin.getRespostaSecreta());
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
        LoginRequest req = new LoginRequest(cpf, senha);
        return req;
    }

    private static RedefinirSenhaRequest redefinir(String cpf, String resposta, String novaSenha) {
        RedefinirSenhaRequest req = new RedefinirSenhaRequest(cpf, resposta, novaSenha);
        return req;
    }
}
