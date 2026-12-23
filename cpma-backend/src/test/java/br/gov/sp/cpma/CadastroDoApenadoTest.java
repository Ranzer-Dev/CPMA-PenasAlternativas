package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroUsuarioRequest;
import br.gov.sp.cpma.api.dto.UsuarioListaResponse;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        assertCpfRepetido(() -> usuarios.atualizar(outro.getIdUsuario(), naVersao(pedido(CPF_COM_PONTOS, "1a"), outro.getIdUsuario())));
    }

    @Test
    @DisplayName("Salvar o proprio apenado com o CPF pontuado nao e repeticao, e continua so com numeros")
    void editarComOProprioCpfPontuado() {
        Long id = usuarios.cadastrar(pedido(CPF, "1a")).getIdUsuario();

        assertEquals(CPF, usuarios.atualizar(id, naVersao(pedido(CPF_COM_PONTOS, "1a"), id)).getCpf());
    }

    @Test
    @DisplayName("Dois apenados podem ter o mesmo codigo, no cadastro e na edicao")
    void codigoRepetido() {
        usuarios.cadastrar(pedido(CPF, "1a"));
        Long outro = usuarios.cadastrar(pedido(OUTRO_CPF, "1a")).getIdUsuario();

        usuarios.atualizar(outro, naVersao(pedido(OUTRO_CPF, "1b"), outro));
        assertEquals("1a", usuarios.atualizar(outro, naVersao(pedido(OUTRO_CPF, "1a"), outro)).getCodigo());
    }

    @Test
    @DisplayName("B45: a lista nao traz a foto, so diz se ha uma; a foto vem pelo id")
    void listaSemFoto() {
        CadastroUsuarioRequest comFoto = pedido(CPF, "1a");
        comFoto.setFoto("data:image/jpeg;base64,QUFB");
        Long id = usuarios.cadastrar(comFoto).getIdUsuario();
        Long semFoto = usuarios.cadastrar(pedido(OUTRO_CPF, "1b")).getIdUsuario();

        UsuarioListaResponse naLista = usuarios.listarTodos().stream().filter(u -> u.idUsuario().equals(id)).findFirst().orElseThrow();
        assertTrue(naLista.temFoto());
        assertEquals("Apenado de teste", naLista.nome());
        assertFalse(usuarios.listarTodos().stream().filter(u -> u.idUsuario().equals(semFoto)).findFirst().orElseThrow().temFoto());
        assertEquals("data:image/jpeg;base64,QUFB", usuarios.buscarPorId(id).getFoto());
    }

    private static void assertCpfRepetido(org.junit.jupiter.api.function.Executable acao) {
        assertEquals("CPF_ALREADY_EXISTS", assertThrows(DomainException.class, acao).getCode());
    }

    /** A edicao leva a versao gravada, como o formulario aberto agora (B59). */
    private CadastroUsuarioRequest naVersao(CadastroUsuarioRequest pedido, Long id) {
        pedido.setVersao(usuarios.buscarPorId(id).getVersao());
        return pedido;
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
