package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroPenaRequest;
import br.gov.sp.cpma.api.dto.CadastroRegistroTrabalhoRequest;
import br.gov.sp.cpma.api.dto.RegistroLancadoResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.PenaService;
import br.gov.sp.cpma.domain.service.RegistroTrabalhoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Com o banco de verdade: nenhuma hora conta duas vezes nem vai para o lugar errado, e a edicao da pena respeita o que ja foi cumprido. */
@SpringBootTest
@TesteComBanco
class RegrasDasHorasTest {

    private static final LocalDate DIA = LocalDate.of(2026, 1, 12);

    @Autowired
    private RegistroTrabalhoService registros;
    @Autowired
    private PenaService penas;
    @Autowired
    private JdbcTemplate banco;

    private Long admin;
    private Long tipo;
    private Long principal;
    private Long vinculada;
    private Long deFora;
    private Long usuario;
    private Long pena;

    @BeforeEach
    void criarPena() {
        String unico = UUID.randomUUID().toString();
        admin = inserir("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin", unico);
        tipo = inserir("INSERT INTO \"tipo_de_instituição\" (criado_em, tipo) VALUES (now(), ?) RETURNING id_tipo", unico);
        principal = instituicao("principal");
        vinculada = instituicao("vinculada");
        deFora = instituicao("de fora");
        usuario = inserir("INSERT INTO usuario (cpf, codigo, criado_em, nome, fk_administrador_id_admin) VALUES (?, 'novo', now(), 'u', ?) RETURNING id_usuario", unico, admin);
        pena = novaPena();
        banco.update("INSERT INTO pena_instituicao (fk_pena_id_pena, fk_instituicao_id_instituicao) VALUES (?, ?)", pena, vinculada);
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM registro_de_trabalho WHERE fk_pena_id_pena IN (SELECT id_pena FROM pena WHERE fk_usuario_id_usuario = ?)", usuario);
        banco.update("DELETE FROM pena_instituicao WHERE fk_pena_id_pena = ?", pena);
        banco.update("DELETE FROM pena WHERE fk_usuario_id_usuario = ?", usuario);
        banco.update("DELETE FROM usuario WHERE id_usuario = ?", usuario);
        banco.update("DELETE FROM instituicao WHERE tipo = ?", tipo);
        banco.update("DELETE FROM \"tipo_de_instituição\" WHERE id_tipo = ?", tipo);
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    // ---------- a mesma hora nao conta duas vezes ----------

    @Test
    @DisplayName("Oito envios iguais ao mesmo tempo gravam uma jornada so")
    void enviosSimultaneos() throws Exception {
        List<Callable<?>> envios = Collections.nCopies(8, () -> lancar(pena, "08:00", "12:00", null));

        for (int i = 0; i < 10; i++) {
            banco.update("DELETE FROM registro_de_trabalho WHERE fk_pena_id_pena = ?", pena);
            List<String> respostas = aoMesmoTempo(envios);

            assertEquals(1, Collections.frequency(respostas, "ok"), respostas.toString());
            assertEquals(7, Collections.frequency(respostas, "JORNADA_SOBREPOSTA"), respostas.toString());
            assertEquals(240, minutos(pena));
        }
    }

    @Test
    @DisplayName("O mesmo horario nao conta em duas penas do apenado; horario seguido conta")
    void mesmoHorarioEmDuasPenas() {
        Long outra = novaPena();
        lancar(pena, "08:00", "12:00", null);

        assertRecusa("JORNADA_SOBREPOSTA", () -> lancar(outra, "11:00", "15:00", null));
        lancar(outra, "12:00", "15:00", null);

        assertEquals(240, minutos(pena));
        assertEquals(180, minutos(outra));
    }

    // ---------- pena cumprida ----------

    @Test
    @DisplayName("De dois lancamentos simultaneos que completariam a pena, so um entra; excluir ou aumentar o total reabre (B55)")
    void penaCumprida() throws Exception {
        for (int i = 0; i < 10; i++) {
            banco.update("DELETE FROM registro_de_trabalho WHERE fk_pena_id_pena = ?", pena);
            banco.update("UPDATE pena SET horas_totais = 4 WHERE id_pena = ?", pena);
            List<String> respostas = aoMesmoTempo(List.of(
                    () -> lancar(pena, "08:00", "12:00", null), () -> lancar(pena, "13:00", "17:00", null)));

            assertEquals(List.of("PENA_CONCLUIDA", "ok"), respostas.stream().sorted().toList());
            assertEquals(240, minutos(pena));
        }
        banco.update("UPDATE pena SET horas_totais = 5 WHERE id_pena = ?", pena);
        lancar(pena, "18:00", "20:00", null);
        assertRecusa("PENA_CONCLUIDA", () -> lancar(pena, "20:00", "21:00", null));

        banco.update("DELETE FROM registro_de_trabalho WHERE fk_pena_id_pena = ? AND minutos_cumpridos = 120", pena);
        lancar(pena, "20:00", "21:00", null);
        assertEquals(300, minutos(pena));
    }

    @Test
    @DisplayName("Reenviar a jornada que completou a pena continua dizendo que ela ja existe")
    void reenvioDaQueCompletou() {
        banco.update("UPDATE pena SET horas_totais = 4 WHERE id_pena = ?", pena);
        lancar(pena, "08:00", "12:00", null);

        assertRecusa("JORNADA_SOBREPOSTA", () -> lancar(pena, "08:00", "12:00", null));
    }

    // ---------- mais de 8 h no dia: grava e avisa ----------

    @Test
    @DisplayName("Passar de 8 h no dia, somando as penas do apenado, grava e avisa; 8 h exatas nao avisam")
    void maisDeOitoHorasNoDia() {
        Long outra = novaPena();

        assertNull(lancar(pena, "08:00", "16:00", null).getAviso());
        String aviso = lancar(outra, "16:00", "16:01", null).getAviso();

        assertTrue(aviso != null && aviso.contains("12/01/2026") && aviso.contains("8h01"), aviso);
        assertEquals(480, minutos(pena));
        assertEquals(1, minutos(outra));
    }

    // ---------- instituicao ----------

    @Test
    @DisplayName("A jornada so entra em instituicao da pena; sem informar, vale a principal")
    void instituicaoDaPena() {
        assertRecusa("INSTITUICAO_FORA_DA_PENA", () -> lancar(pena, "08:00", "12:00", deFora));
        assertRecusa("INSTITUICAO_NOT_FOUND", () -> lancar(pena, "08:00", "12:00", 99999999L));
        assertEquals(0, minutos(pena));

        assertEquals(principal, lancar(pena, "08:00", "09:00", null).getInstituicaoId());
        assertEquals(principal, lancar(pena, "09:00", "10:00", principal).getInstituicaoId());
        assertEquals(vinculada, lancar(pena, "10:00", "11:00", vinculada).getInstituicaoId());
    }

    // ---------- edicao da pena ----------

    @Test
    @DisplayName("O total de horas nao fica abaixo do que ja foi cumprido")
    void totalAbaixoDoCumprido() {
        lancar(pena, "08:00", "12:20", null);

        assertRecusa("HORAS_ABAIXO_DO_CUMPRIDO", () -> editar(r -> r.setHorasTotais(4)));
        assertEquals(100, banco.queryForObject("SELECT horas_totais FROM pena WHERE id_pena = ?", Integer.class, pena));
        editar(r -> r.setHorasTotais(5));
    }

    @Test
    @DisplayName("O inicio nao passa para depois de uma jornada lancada")
    void inicioDepoisDaJornada() {
        lancar(pena, "08:00", "12:00", null);

        assertRecusa("INICIO_DEPOIS_DE_JORNADA", () -> editar(r -> r.setDataInicio(DIA.plusDays(1))));
        editar(r -> r.setDataInicio(DIA));
    }

    @Test
    @DisplayName("Pena que ja estava assim no banco continua editavel nos outros campos")
    void penaAntigaContinuaEditavel() {
        lancar(pena, "08:00", "12:00", null);
        banco.update("UPDATE pena SET horas_totais = 2, data_inicio = ? WHERE id_pena = ?", DIA.plusDays(5), pena);

        editar(r -> {
            r.setHorasTotais(3);
            r.setDataInicio(DIA.plusDays(4));
            r.setDescricao("processo");
        });
    }

    @Test
    @DisplayName("Adiar o inicio e lancar jornada antes dele, ao mesmo tempo: so um dos dois passa")
    void edicaoELancamentoSimultaneos() throws Exception {
        for (int i = 0; i < 10; i++) {
            banco.update("DELETE FROM registro_de_trabalho WHERE fk_pena_id_pena = ?", pena);
            banco.update("UPDATE pena SET data_inicio = '2026-01-10' WHERE id_pena = ?", pena);

            List<String> respostas = aoMesmoTempo(List.of(
                    () -> lancar(pena, "08:00", "12:00", null),
                    () -> editar(r -> r.setDataInicio(DIA.plusDays(1)))));

            assertEquals(1, Collections.frequency(respostas, "ok"), respostas.toString());
        }
    }

    @Test
    @DisplayName("Cadastro e edicao recusam horas fora do limite e termino antes do inicio")
    void limitesDaPena() {
        assertRecusa("HORAS_INVALIDAS", () -> editar(r -> r.setHorasTotais(0)));
        assertRecusa("HORAS_INVALIDAS", () -> editar(r -> r.setHorasTotais(5001)));
        assertRecusa("HORAS_INVALIDAS", () -> editar(r -> r.setHorasSemanais(-1)));
        assertRecusa("HORAS_INVALIDAS", () -> editar(r -> r.setHorasSemanais(45)));
        assertRecusa("TERMINO_ANTES_DO_INICIO", () -> editar(r -> r.setDataTermino(LocalDate.of(2026, 1, 9))));
        editar(r -> r.setDataTermino(LocalDate.of(2026, 1, 10)));

        CadastroPenaRequest nova = new CadastroPenaRequest();
        nova.setUsuarioId(usuario);
        nova.setInstituicaoId(principal);
        nova.setTipoPena("PSC");
        nova.setDataInicio(DIA);
        nova.setHorasSemanais(8);
        nova.setHorasTotais(Integer.MAX_VALUE);
        assertRecusa("HORAS_INVALIDAS", () -> penas.cadastrar(nova));
        nova.setHorasTotais(5000);
        nova.setDataTermino(DIA.minusDays(1));
        assertRecusa("TERMINO_ANTES_DO_INICIO", () -> penas.cadastrar(nova));
        nova.setDataTermino(null);
        penas.cadastrar(nova);
    }

    // ---------- apoio ----------

    private List<String> aoMesmoTempo(List<Callable<?>> acoes) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(acoes.size());
        try {
            CountDownLatch largada = new CountDownLatch(1);
            List<Future<String>> pedidos = new ArrayList<>();
            for (Callable<?> acao : acoes) {
                pedidos.add(executor.submit(() -> {
                    largada.await();
                    try {
                        acao.call();
                        return "ok";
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
            return respostas;
        } finally {
            executor.shutdownNow();
        }
    }

    private static void assertRecusa(String codigo, Executable acao) {
        DomainException ex = assertThrows(DomainException.class, acao, codigo);
        assertEquals(codigo, ex.getCode());
        assertTrue(ex.getStatus().is4xxClientError());
    }

    private Object editar(java.util.function.Consumer<CadastroPenaRequest> mudanca) {
        CadastroPenaRequest req = new CadastroPenaRequest();
        mudanca.accept(req);
        return penas.atualizar(pena, req);
    }

    private RegistroLancadoResponse lancar(Long penaId, String entrada, String saida, Long instituicaoId) {
        CadastroRegistroTrabalhoRequest req = new CadastroRegistroTrabalhoRequest();
        req.setPenaId(penaId);
        req.setInstituicaoId(instituicaoId);
        req.setDataTrabalho(DIA);
        req.setHorarioInicio(entrada);
        req.setHorarioSaida(saida);
        return registros.registrar(req);
    }

    private long minutos(Long penaId) {
        return registros.obterResumo(penaId).getMinutosCumpridos();
    }

    private Long novaPena() {
        return inserir("INSERT INTO pena (criado_em, data_inicio, horas_semanais, horas_totais, tempo_pena, tipo_pena, fk_instituicao_id_instituicao, fk_usuario_id_usuario) "
                + "VALUES (now(), '2026-01-10', 8, 100, 3, 'PSC', ?, ?) RETURNING id_pena", principal, usuario);
    }

    private Long instituicao(String nome) {
        return inserir("INSERT INTO instituicao (criado_em, nome, tipo) VALUES (now(), ?, ?) RETURNING id_instituicao", nome, tipo);
    }

    private Long inserir(String sql, Object... valores) {
        return banco.queryForObject(sql, Long.class, valores);
    }
}
