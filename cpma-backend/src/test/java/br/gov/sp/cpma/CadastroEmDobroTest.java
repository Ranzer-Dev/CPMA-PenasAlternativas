package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroInstituicaoRequest;
import br.gov.sp.cpma.api.dto.CadastroTipoInstituicaoRequest;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.InstituicaoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** B65: o mesmo tipo, ou a mesma instituicao na mesma cidade, nao entra duas vezes. */
@SpringBootTest
@TesteComBanco
class CadastroEmDobroTest {

    @Autowired
    private InstituicaoService servico;
    @Autowired
    private JdbcTemplate banco;

    private String marca;
    private Long tipo;

    @BeforeEach
    void criarTipo() {
        marca = UUID.randomUUID().toString().substring(0, 8);
        tipo = servico.cadastrarTipo(new CadastroTipoInstituicaoRequest("Tipo " + marca)).idTipo();
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM instituicao WHERE nome ILIKE ?", "%" + marca + "%");
        banco.update("DELETE FROM \"tipo_de_instituição\" WHERE tipo ILIKE ?", "%" + marca + "%");
    }

    private CadastroInstituicaoRequest instituicao(String nome, String cidade) {
        CadastroInstituicaoRequest req = new CadastroInstituicaoRequest();
        req.setNome(nome);
        req.setCidade(cidade);
        req.setTipoId(tipo);
        return req;
    }

    private static void recusada(String codigo, org.junit.jupiter.api.function.Executable acao) {
        DomainException e = assertThrows(DomainException.class, acao);
        assertEquals(codigo, e.getCode());
        assertEquals(HttpStatus.CONFLICT, e.getStatus());
    }

    @Test
    @DisplayName("Tipo com o mesmo nome, mudando so maiusculas e espacos, e recusado com 409")
    void tipoRepetido() {
        recusada("TIPO_INSTITUICAO_DUPLICADO", () -> servico.cadastrarTipo(new CadastroTipoInstituicaoRequest("  tipo " + marca.toUpperCase() + " ")));
        assertEquals(1, banco.queryForObject("SELECT count(*) FROM \"tipo_de_instituição\" WHERE tipo ILIKE ?", Integer.class, "%" + marca + "%"));
    }

    @Test
    @DisplayName("Mesma instituicao na mesma cidade e recusada; em outra cidade, ou sem cidade uma vez so, entra")
    void instituicaoRepetida() {
        servico.cadastrar(instituicao("Escola " + marca, "Votorantim"));
        recusada("INSTITUICAO_DUPLICADA", () -> servico.cadastrar(instituicao(" escola " + marca + " ", "votorantim")));
        assertDoesNotThrow(() -> servico.cadastrar(instituicao("Escola " + marca, "Sorocaba")));
        assertDoesNotThrow(() -> servico.cadastrar(instituicao("Escola " + marca, null)));
        recusada("INSTITUICAO_DUPLICADA", () -> servico.cadastrar(instituicao("Escola " + marca, " ")));
        assertEquals(3, banco.queryForObject("SELECT count(*) FROM instituicao WHERE nome ILIKE ?", Integer.class, "%" + marca + "%"));
    }

    @Test
    @DisplayName("Editar mantendo o proprio nome passa; renomear para o de outra na mesma cidade e recusado")
    void edicao() {
        Long a = servico.cadastrar(instituicao("Creche " + marca, "Votorantim")).getIdInstituicao();
        servico.cadastrar(instituicao("Lar " + marca, "Votorantim"));
        assertDoesNotThrow(() -> servico.atualizar(a, instituicao("Creche " + marca, "Votorantim")));
        recusada("INSTITUICAO_DUPLICADA", () -> servico.atualizar(a, instituicao("Lar " + marca, "Votorantim")));
    }
}
