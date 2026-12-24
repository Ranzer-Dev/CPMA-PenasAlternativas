package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.domain.entity.AcaoAdministrativa;
import br.gov.sp.cpma.api.dto.LoginRequest;
import br.gov.sp.cpma.api.dto.LoginResponse;
import br.gov.sp.cpma.api.dto.PrimeiroAcessoRequest;
import br.gov.sp.cpma.api.dto.RedefinirSenhaRequest;
import br.gov.sp.cpma.api.dto.TrocarSenhaRequest;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.entity.Administrador;
import br.gov.sp.cpma.domain.repository.AdministradorRepository;
import br.gov.sp.cpma.domain.util.Cpf;
import br.gov.sp.cpma.domain.util.LimiteDeTentativas;
import br.gov.sp.cpma.domain.util.PasswordHasher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

@Service
public class AuthService {

    /** Senha que versoes antigas criavam sozinhas e que esta publicada no repositorio: nunca mais da acesso. */
    private static final String SENHA_PUBLICA = "admin123";
    private static final int TAMANHO_MINIMO_SENHA = 6;

    private final AdministradorRepository adminRepository;
    private final TokenService tokenService;
    private final LimiteDeTentativas limite = new LimiteDeTentativas(5, Duration.ofMinutes(5), Clock.systemUTC());

    private final RegistroDeEventos eventos;

    public AuthService(AdministradorRepository adminRepository, TokenService tokenService, RegistroDeEventos eventos) {
        this.eventos = eventos;
        this.adminRepository = adminRepository;
        this.tokenService = tokenService;
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest req) {
        Administrador admin = comSenhaCerta(req.cpf(), req.senha());
        if (SENHA_PUBLICA.equals(req.senha())) {
            throw new DomainException("SENHA_PADRAO", "Esta conta ainda usa a senha padrao do sistema. Troque a senha para entrar.", HttpStatus.FORBIDDEN);
        }
        return sessao(admin);
    }

    @Transactional(readOnly = true)
    public boolean primeiroAcessoPendente() {
        return adminRepository.count() == 0;
    }

    /** Cria o primeiro administrador. So vale enquanto nao existe nenhum. */
    @Transactional
    public LoginResponse primeiroAcesso(PrimeiroAcessoRequest req) {
        if (!primeiroAcessoPendente()) {
            throw new DomainException("ADMIN_JA_EXISTE", "O sistema ja tem administrador. Entre com a sua conta.", HttpStatus.CONFLICT);
        }
        Administrador admin = new Administrador();
        admin.setNome(req.nome().trim());
        admin.setCpf(Cpf.soDigitos(req.cpf()));
        admin.setNivelPermissao(1);
        admin.setRespostaSecreta(req.respostaSecreta().trim());
        definirSenha(admin, req.senha());
        Administrador salvo = adminRepository.save(admin);
        eventos.registrar(salvo.getIdAdmin(), salvo.getNome(), AcaoAdministrativa.ADMINISTRADOR_CRIADO, null, null, "Primeiro acesso do sistema");
        return sessao(salvo);
    }

    @Transactional
    public void trocarSenha(TrocarSenhaRequest req) {
        Administrador admin = comSenhaCerta(req.cpf(), req.senhaAtual());
        definirSenha(admin, req.novaSenha());
        if (req.respostaSecreta() != null && !req.respostaSecreta().isBlank()) {
            admin.setRespostaSecreta(req.respostaSecreta().trim());
        }
        adminRepository.save(admin);
        eventos.registrar(admin.getIdAdmin(), admin.getNome(), AcaoAdministrativa.SENHA_TROCADA, null, null, "Senha trocada; sessoes abertas encerradas");
    }

    @Transactional
    public void redefinirSenha(RedefinirSenhaRequest req) {
        String chave = Cpf.soDigitos(req.cpf());
        limite.exigirLivre(chave);
        Administrador admin = buscarPorCpf(req.cpf()).orElseThrow(() -> {
            limite.registrarErro(chave);
            return new DomainException("ADMIN_NOT_FOUND", "Administrador nao encontrado para o CPF informado.", HttpStatus.NOT_FOUND);
        });

        if (!respostaConfere(admin.getRespostaSecreta(), req.respostaSecreta())) {
            limite.registrarErro(chave);
            throw new DomainException("INVALID_SECRET_ANSWER", "Resposta secreta incorreta.", HttpStatus.UNAUTHORIZED);
        }

        definirSenha(admin, req.novaSenha());
        adminRepository.save(admin);
        limite.esquecer(chave);
        eventos.registrar(admin.getIdAdmin(), admin.getNome(), AcaoAdministrativa.SENHA_REDEFINIDA, null, null,
                "Senha redefinida pela resposta secreta; sessoes abertas encerradas");
    }

    private Administrador comSenhaCerta(String cpf, String senha) {
        String chave = Cpf.soDigitos(cpf);
        limite.exigirLivre(chave);
        Optional<Administrador> admin = buscarPorCpf(cpf).filter(a -> PasswordHasher.matches(senha, a.getSenha()));
        if (admin.isEmpty()) {
            limite.registrarErro(chave);
            throw new DomainException("INVALID_CREDENTIALS", "CPF ou senha incorretos.", HttpStatus.UNAUTHORIZED);
        }
        limite.esquecer(chave);
        return admin.get();
    }

    private static void definirSenha(Administrador admin, String nova) {
        if (nova.length() < TAMANHO_MINIMO_SENHA || SENHA_PUBLICA.equals(nova)) {
            throw new DomainException("SENHA_FRACA", "Escolha outra senha, com pelo menos " + TAMANHO_MINIMO_SENHA
                    + " caracteres e diferente da senha padrao do sistema.", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        admin.setSenha(PasswordHasher.hash(nova));
        admin.encerrarSessoes();
    }

    private LoginResponse sessao(Administrador admin) {
        String token = tokenService.gerarTokenAdmin(
                admin.getIdAdmin(),
                admin.getCpf(),
                admin.getNome(),
                admin.getNivelPermissao() != null ? admin.getNivelPermissao() : 1,
                admin.getVersaoSessao()
        );
        return new LoginResponse(admin.getIdAdmin(), admin.getNome(), admin.getCpf(), admin.getNivelPermissao(), token);
    }

    /** Procura pelo CPF so com digitos e, se nao achar, pelo CPF como foi digitado (cadastros antigos com mascara). */
    private Optional<Administrador> buscarPorCpf(String cpf) {
        return adminRepository.findByCpf(Cpf.soDigitos(cpf))
                .or(() -> adminRepository.findByCpf(cpf));
    }

    /** Sem diferenciar maiusculas nem espacos nas pontas; sem resposta cadastrada nunca confere. */
    private static boolean respostaConfere(String cadastrada, String informada) {
        return cadastrada != null && !cadastrada.isBlank() && cadastrada.trim().equalsIgnoreCase(informada.trim());
    }
}
