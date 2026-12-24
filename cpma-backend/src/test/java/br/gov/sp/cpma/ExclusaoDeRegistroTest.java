package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroRegistroTrabalhoRequest;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.service.PenaService;
import br.gov.sp.cpma.domain.service.RegistroTrabalhoService;
import br.gov.sp.cpma.domain.service.UsuarioService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Com o banco de verdade: apagar um registro tira as horas do total e deixa rastro. */
@SpringBootTest
@TesteComBanco
class ExclusaoDeRegistroTest {

    @Autowired
    private RegistroTrabalhoService registroService;
    @Autowired
    private UsuarioService usuarioService;
    @Autowired
    private PenaService penaService;
    @Autowired
    private JdbcTemplate banco;

    private Long admin;
    private Long tipo;
    private Long instituicao;
    private Long usuario;
    private Long pena;

    @BeforeEach
    void criarPena() {
        String unico = UUID.randomUUID().toString();
        admin = inserir("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin", unico);
        tipo = inserir("INSERT INTO \"tipo_de_instituição\" (criado_em, tipo) VALUES (now(), ?) RETURNING id_tipo", unico);
        instituicao = inserir("INSERT INTO instituicao (criado_em, nome, tipo) VALUES (now(), 'i', ?) RETURNING id_instituicao", tipo);
        usuario = inserir("INSERT INTO usuario (cpf, codigo, criado_em, nome, fk_administrador_id_admin) VALUES (?, 'novo', now(), 'u', ?) RETURNING id_usuario", unico, admin);
        pena = inserir("INSERT INTO pena (criado_em, data_inicio, horas_semanais, horas_totais, tempo_pena, tipo_pena, fk_instituicao_id_instituicao, fk_usuario_id_usuario) "
                + "VALUES (now(), '2026-01-10', 8, 100, 3, 'PSC', ?, ?) RETURNING id_pena", instituicao, usuario);
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM evento_administrativo WHERE id_admin = ?", admin);
        banco.update("DELETE FROM registro_de_trabalho WHERE fk_pena_id_pena = ?", pena);
        banco.update("DELETE FROM pena WHERE id_pena = ?", pena);
        banco.update("DELETE FROM usuario WHERE id_usuario = ?", usuario);
        banco.update("DELETE FROM instituicao WHERE id_instituicao = ?", instituicao);
        banco.update("DELETE FROM \"tipo_de_instituição\" WHERE id_tipo = ?", tipo);
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    @Test
    @DisplayName("As horas saem do total, o mesmo horario pode ser lancado de novo, e com jornada nem a pena nem o apenado saem")
    void excluirCorrigeOTotalEDeixaRastro() {
        Long errado = lancar("07:00", "17:00");
        lancar("18:00", "20:00");

        registroService.excluir(errado, new AdminAutenticado(admin, "a"));

        assertEquals(120, registroService.obterResumo(pena).getMinutosCumpridos());
        lancar("07:00", "11:00");
        assertEquals(360, registroService.obterResumo(pena).getMinutosCumpridos());

        AdminAutenticado delegada = new AdminAutenticado(admin, "a");
        assertEquals("APENADO_COM_JORNADA", assertThrows(DomainException.class, () -> usuarioService.excluir(usuario, delegada)).getCode());
        assertEquals("PENA_COM_JORNADA", assertThrows(DomainException.class, () -> penaService.excluir(pena, delegada)).getCode());
        assertEquals(360, registroService.obterResumo(pena).getMinutosCumpridos());
    }

    @Test
    @DisplayName("Sem jornada, o apenado sai com penas e codigos; o registro de acesso e a exclusao ficam")
    void excluirApenadoPreservaAuditoria() {
        Long codigo = inserir("INSERT INTO codigo_acesso_apenado (codigo, data_expiracao, data_geracao, status, fk_admin_id_admin, fk_usuario_id_usuario) "
                + "VALUES ('X', now(), now(), 'USADO', ?, ?) RETURNING id_codigo_acesso", admin, usuario);
        Long log = inserir("INSERT INTO log_acesso_apenado (data_hora, mensagem, metodo, sucesso, fk_codigo_acesso_id, fk_usuario_id_usuario) "
                + "VALUES (now(), 'ok', 'ETAPA2_BIOMETRIA', 1, ?, ?) RETURNING id_log", codigo, usuario);

        usuarioService.excluir(usuario, new AdminAutenticado(admin, "a"));

        assertEquals(0, banco.queryForObject("SELECT count(*) FROM usuario WHERE id_usuario = ?", Integer.class, usuario));
        assertEquals(1, banco.queryForObject("SELECT count(*) FROM log_acesso_apenado WHERE id_log = ? AND fk_usuario_id_usuario IS NULL", Integer.class, log));
        assertEquals(1, eventos());
        banco.update("DELETE FROM log_acesso_apenado WHERE id_log = ?", log);
    }

    @Test
    @DisplayName("Duas exclusoes ao mesmo tempo: uma apaga, a outra recebe 404, e fica um evento so")
    void exclusaoSimultanea() throws Exception {
        Long registro = lancar("08:00", "12:00");
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch largada = new CountDownLatch(1);
            List<Future<String>> pedidos = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                pedidos.add(executor.submit(() -> {
                    largada.await();
                    try {
                        registroService.excluir(registro, new AdminAutenticado(admin, "a"));
                        return "apagou";
                    } catch (DomainException e) {
                        return e.getCode();
                    }
                }));
            }
            largada.countDown();
            List<String> respostas = new ArrayList<>();
            for (Future<String> pedido : pedidos) {
                respostas.add(pedido.get(20, TimeUnit.SECONDS));
            }
            assertEquals(List.of("REGISTRO_NOT_FOUND", "apagou"), respostas.stream().sorted().toList());
            assertEquals(1, eventos());
        } finally {
            executor.shutdownNow();
        }
    }

    private int eventos() {
        return banco.queryForObject("SELECT count(*) FROM evento_administrativo WHERE id_usuario = ?", Integer.class, usuario);
    }

    private Long lancar(String entrada, String saida) {
        CadastroRegistroTrabalhoRequest req = new CadastroRegistroTrabalhoRequest();
        req.setPenaId(pena);
        req.setDataTrabalho(LocalDate.of(2026, 1, 12));
        req.setHorarioInicio(entrada);
        req.setHorarioSaida(saida);
        return registroService.registrar(req).getIdRegistro();
    }

    private Long inserir(String sql, Object... valores) {
        return banco.queryForObject(sql, Long.class, valores);
    }
}
