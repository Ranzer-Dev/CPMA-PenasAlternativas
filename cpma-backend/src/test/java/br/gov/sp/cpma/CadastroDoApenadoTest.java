package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroUsuarioRequest;
import br.gov.sp.cpma.api.dto.UsuarioResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.UsuarioService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Com o banco de verdade: quem identifica o apenado e o CPF, escrito de qualquer jeito; o codigo pode se repetir. */
@SpringBootTest
@TesteComBanco
class CadastroDoApenadoTest {

    private static final String CPF = "71428793860";
    private static final String CPF_COM_PONTOS = "714.287.938-60";
    private static final String OUTRO_CPF = "11144477735";

    @Autowired
    private UsuarioService usuarios;
    @Autowired
    private JdbcTemplate banco;

    private Long admin;

    @BeforeEach
    void criarAdmin() {
        admin = banco.queryForObject("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin",
                Long.class, UUID.randomUUID().toString());
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM usuario WHERE fk_administrador_id_admin = ?", admin);
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    @Test
    @DisplayName("O mesmo CPF com e sem pontos e a mesma pessoa, no cadastro e na edicao")
    void mesmoCpfComESemPontos() {
        assertEquals(CPF, usuarios.cadastrar(pedido(CPF_COM_PONTOS, "1a")).getCpf());

        assertCpfRepetido(() -> usuarios.cadastrar(pedido(CPF, "1b")));
        assertCpfRepetido(() -> usuarios.cadastrar(pedido(CPF_COM_PONTOS, "1b")));

        UsuarioResponse outro = usuarios.cadastrar(pedido(OUTRO_CPF, "1a"));
        assertCpfRepetido(() -> usuarios.atualizar(outro.getIdUsuario(), pedido(CPF_COM_PONTOS, "1a")));
    }

    @Test
    @DisplayName("Salvar o proprio apenado com o CPF pontuado nao e repeticao, e continua so com numeros")
    void editarComOProprioCpfPontuado() {
        Long id = usuarios.cadastrar(pedido(CPF, "1a")).getIdUsuario();

        assertEquals(CPF, usuarios.atualizar(id, pedido(CPF_COM_PONTOS, "1a")).getCpf());
    }

    @Test
    @DisplayName("Dois apenados podem ter o mesmo codigo, no cadastro e na edicao")
    void codigoRepetido() {
        usuarios.cadastrar(pedido(CPF, "1a"));
        Long outro = usuarios.cadastrar(pedido(OUTRO_CPF, "1a")).getIdUsuario();

        usuarios.atualizar(outro, pedido(OUTRO_CPF, "1b"));
        assertEquals("1a", usuarios.atualizar(outro, pedido(OUTRO_CPF, "1a")).getCodigo());
    }

    private static void assertCpfRepetido(org.junit.jupiter.api.function.Executable acao) {
        assertEquals("CPF_ALREADY_EXISTS", assertThrows(DomainException.class, acao).getCode());
    }

    private CadastroUsuarioRequest pedido(String cpf, String codigo) {
        CadastroUsuarioRequest req = new CadastroUsuarioRequest();
        req.setNome("Apenado de teste");
        req.setCpf(cpf);
        req.setCodigo(codigo);
        req.setAdminId(admin);
        return req;
    }
}
