package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CodigoAcessoResponse;
import br.gov.sp.cpma.api.dto.GerarCodigoAcessoRequest;
import br.gov.sp.cpma.api.dto.ReconhecimentoFacialRequest;
import br.gov.sp.cpma.api.dto.ReconhecimentoFacialResponse;
import br.gov.sp.cpma.api.dto.ValidarCodigoEtapa1Request;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.service.BiometriaClientService;
import br.gov.sp.cpma.domain.service.BiometriaClientService.BiometriaCompareResult;
import br.gov.sp.cpma.domain.service.TotemService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * B11, B12 e B13: reconhecimento 1:N, etapa 2 sem segurar o banco durante a chamada ao servico facial,
 * e codigos de acesso que nao se acumulam nem se repetem. Banco de verdade e servico facial simulado.
 * O contexto e descartado porque o limite de codigos errados e o sorteio ficam no servico.
 */
@DirtiesContext
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TesteComBanco
@TotemDeTeste
class CodigoEReconhecimentoTest {

    @LocalServerPort
    private int porta;
    @Value("${cpma.totem.terminal-key}")
    private String chave;
    @Autowired
    private TotemService totem;
    @Autowired
    private JdbcTemplate banco;
    @Autowired
    private PlatformTransactionManager transacoes;
    @MockBean
    private BiometriaClientService biometria;

    private Long admin;
    private final List<Long> usuarios = new ArrayList<>();
    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void preparar() {
        admin = banco.queryForObject("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin",
                Long.class, UUID.randomUUID().toString());
        // quem nao for simulado nao confere
        when(biometria.compararFaces(anyString(), anyString(), anyDouble())).thenReturn(new BiometriaCompareResult(false, 0.10));
        // so os apenados deste teste entram no reconhecimento
        banco.update("UPDATE usuario SET foto = NULL WHERE foto LIKE 'FOTO-%'");
    }

    @AfterEach
    void apagar() {
        for (Long u : usuarios) {
            banco.update("DELETE FROM log_acesso_apenado WHERE fk_usuario_id_usuario = ?", u);
            banco.update("DELETE FROM codigo_acesso_apenado WHERE fk_usuario_id_usuario = ?", u);
            banco.update("DELETE FROM usuario WHERE id_usuario = ?", u);
        }
        banco.update("DELETE FROM log_acesso_apenado WHERE fk_usuario_id_usuario IS NULL AND metodo = 'RECONHECIMENTO_FACIAL'");
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    private Long apenado(String nome, String foto) {
        Long id = banco.queryForObject("INSERT INTO usuario (cpf, codigo, criado_em, nome, foto, fk_administrador_id_admin) VALUES (?, '1a', now(), ?, ?, ?) RETURNING id_usuario",
                Long.class, UUID.randomUUID().toString(), nome, foto, admin);
        usuarios.add(id);
        return id;
    }

    private Long codigo(Long usuario, String codigo, String validade) {
        return banco.queryForObject("INSERT INTO codigo_acesso_apenado (codigo, data_expiracao, data_geracao, status, fk_admin_id_admin, fk_usuario_id_usuario) "
                + "VALUES (?, now() + interval '" + validade + "', now(), 'ATIVO', ?, ?) RETURNING id_codigo_acesso", Long.class, codigo, admin, usuario);
    }

    private void confere(String foto, double confianca) {
        when(biometria.compararFaces(anyString(), eq(foto), anyDouble())).thenReturn(new BiometriaCompareResult(true, confianca));
    }

    private void demora(long ms) {
        when(biometria.compararFaces(anyString(), anyString(), anyDouble())).thenAnswer(i -> {
            Thread.sleep(ms);
            return new BiometriaCompareResult(true, 0.95);
        });
    }

    private HttpResponse<String> etapa2(String codigo) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + porta + "/api/v1/totem/etapa2/validar-biometria"))
                .header("Content-Type", "application/json").header("X-Totem-Terminal-Key", chave)
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofString("{\"codigo\":\"" + codigo + "\",\"fotoCapturadaBase64\":\"rosto\"}")).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private String status(Long idCodigo) {
        return banco.queryForObject("SELECT status FROM codigo_acesso_apenado WHERE id_codigo_acesso = ?", String.class, idCodigo);
    }

    // ---------- B11 ----------

    @Test
    @DisplayName("B11: entre dois parecidos acima do limiar, devolve o de maior confianca, nao o primeiro")
    void maisParecido() {
        apenado("Parecido", "FOTO-PARECIDO");
        Long titular = apenado("Titular", "FOTO-TITULAR");
        confere("FOTO-PARECIDO", 0.72);
        confere("FOTO-TITULAR", 0.97);

        ReconhecimentoFacialResponse r = totem.processarReconhecimentoFacial(new ReconhecimentoFacialRequest("rosto"));

        assertEquals(titular, r.getUsuarioId());
        assertEquals(0.97, r.getConfidence(), 0.0001);
    }

    @Test
    @DisplayName("B11: a foto ilegivel de outro apenado e pulada e nao derruba a busca")
    void fotoIlegivelDeOutro() {
        apenado("Foto ruim", "FOTO-ILEGIVEL");
        Long titular = apenado("Titular", "FOTO-TITULAR");
        when(biometria.compararFaces(anyString(), eq("FOTO-ILEGIVEL"), anyDouble()))
                .thenThrow(new DomainException("BIOMETRIC_PHOTO_INVALID", "imagem invalida", HttpStatus.UNPROCESSABLE_ENTITY));
        confere("FOTO-TITULAR", 0.97);

        assertEquals(titular, totem.processarReconhecimentoFacial(new ReconhecimentoFacialRequest("rosto")).getUsuarioId());
    }

    @Test
    @DisplayName("B11: servico facial fora do ar e erro, nao vira 'nao reconhecido'")
    void servicoFora() {
        apenado("Titular", "FOTO-TITULAR");
        when(biometria.compararFaces(anyString(), anyString(), anyDouble()))
                .thenThrow(new DomainException("BIOMETRIC_SERVICE_UNAVAILABLE", "fora", HttpStatus.SERVICE_UNAVAILABLE));

        DomainException e = assertThrows(DomainException.class,
                () -> totem.processarReconhecimentoFacial(new ReconhecimentoFacialRequest("rosto")));
        assertEquals("BIOMETRIC_SERVICE_UNAVAILABLE", e.getCode());
    }

    @Test
    @DisplayName("B11: se nenhuma foto pode ser lida, o problema e a captura: recusa em vez de 'nao reconhecido'")
    void capturaIlegivel() {
        apenado("A", "FOTO-A");
        apenado("B", "FOTO-B");
        when(biometria.compararFaces(anyString(), anyString(), anyDouble()))
                .thenThrow(new DomainException("BIOMETRIC_PHOTO_INVALID", "imagem invalida", HttpStatus.UNPROCESSABLE_ENTITY));

        DomainException e = assertThrows(DomainException.class,
                () -> totem.processarReconhecimentoFacial(new ReconhecimentoFacialRequest("rosto")));
        assertEquals("BIOMETRIC_PHOTO_INVALID", e.getCode());
    }

    // ---------- B12 ----------

    @Test
    @DisplayName("B12: durante a chamada ao servico facial, a etapa 2 nao segura transacao nem trava o codigo")
    void etapa2SemBancoPreso() throws Exception {
        Long u = apenado("Titular", "FOTO-TITULAR");
        Long idCodigo = codigo(u, "771001", "1 hour");
        demora(2500);
        ExecutorService ex = Executors.newSingleThreadExecutor();
        Future<HttpResponse<String>> resposta = ex.submit(() -> etapa2("771001"));
        Thread.sleep(1000);

        String trava = new TransactionTemplate(transacoes).execute(s -> {
            try {
                banco.queryForList("SELECT 1 FROM codigo_acesso_apenado WHERE id_codigo_acesso = ? FOR UPDATE NOWAIT", idCodigo);
                return "livre";
            } catch (Exception e) {
                return "travada";
            }
        });
        Integer presas = banco.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() "
                + "AND state = 'idle in transaction' AND pid <> pg_backend_pid()", Integer.class);

        assertEquals(200, resposta.get(30, TimeUnit.SECONDS).statusCode());
        ex.shutdownNow();
        assertEquals("livre", trava);
        assertEquals(0, presas);
        assertEquals("USADO", status(idCodigo));
    }

    @Test
    @DisplayName("B12: doze etapas 2 lentas ao mesmo tempo nao esgotam as conexoes do banco")
    void etapasLentasNaoEsgotamOBanco() throws Exception {
        int lentas = 12; // o pool padrao tem 10
        for (int i = 0; i < lentas; i++) {
            codigo(apenado("T" + i, "FOTO-T" + i), String.format("8810%02d", i), "1 hour");
        }
        demora(3000);
        ExecutorService ex = Executors.newFixedThreadPool(lentas);
        List<Future<HttpResponse<String>>> respostas = new ArrayList<>();
        for (int i = 0; i < lentas; i++) {
            String cod = String.format("8810%02d", i);
            respostas.add(ex.submit(() -> etapa2(cod)));
        }
        Thread.sleep(1500);

        long inicio = System.nanoTime();
        banco.queryForObject("SELECT 1", Integer.class);
        long ms = Duration.ofNanos(System.nanoTime() - inicio).toMillis();

        int ok = 0;
        for (Future<HttpResponse<String>> r : respostas) {
            if (r.get(60, TimeUnit.SECONDS).statusCode() == 200) ok++;
        }
        ex.shutdownNow();
        assertTrue(ms < 1000, "uma consulta simples esperou " + ms + " ms por conexao");
        assertEquals(lentas, ok);
    }

    @Test
    @DisplayName("B12: o codigo continua de uso unico: duas etapas 2 ao mesmo tempo, so uma entra")
    void usoUnico() throws Exception {
        Long idCodigo = codigo(apenado("Titular", "FOTO-TITULAR"), "772001", "1 hour");
        demora(1000);
        ExecutorService ex = Executors.newFixedThreadPool(2);
        Future<HttpResponse<String>> a = ex.submit(() -> etapa2("772001"));
        Future<HttpResponse<String>> b = ex.submit(() -> etapa2("772001"));
        List<Integer> statusDasRespostas = new ArrayList<>(List.of(a.get(30, TimeUnit.SECONDS).statusCode(), b.get(30, TimeUnit.SECONDS).statusCode()));
        ex.shutdownNow();
        statusDasRespostas.sort(Integer::compare);

        assertEquals(List.of(200, 400), statusDasRespostas);
        assertEquals("USADO", status(idCodigo));
    }

    // ---------- B13 ----------

    private void sorteioFixo(int valor) {
        Object alvo = AopTestUtils.getUltimateTargetObject(totem);
        ReflectionTestUtils.setField(alvo, "random", new SecureRandom() {
            private int vezes;

            @Override
            public int nextInt(int limite) {
                return vezes++ == 0 ? valor : valor + vezes;
            }
        });
    }

    @Test
    @DisplayName("B13: dois apenados nunca ficam com o mesmo numero ativo, e a etapa 1 nao da erro 500")
    void numeroRepetido() throws Exception {
        Long u1 = apenado("U1", "FOTO-U1");
        Long u2 = apenado("U2", "FOTO-U2");
        sorteioFixo(424242);
        CodigoAcessoResponse r1 = totem.gerarCodigoAcesso(new GerarCodigoAcessoRequest(u1, admin, 60));
        sorteioFixo(424242);
        CodigoAcessoResponse r2 = totem.gerarCodigoAcesso(new GerarCodigoAcessoRequest(u2, admin, 60));

        assertNotEquals(r1.codigo(), r2.codigo());
        assertEquals(u1, totem.validarCodigoEtapa1(new ValidarCodigoEtapa1Request(r1.codigo(), null)).getUsuarioId());
    }

    @Test
    @DisplayName("B13: pedidos simultaneos de codigo para o mesmo apenado deixam um so ativo")
    void pedidosSimultaneos() throws Exception {
        Long u = apenado("S", "FOTO-S");
        int threads = 8;
        ExecutorService ex = Executors.newFixedThreadPool(threads);
        for (int rodada = 0; rodada < 5; rodada++) {
            CyclicBarrier largada = new CyclicBarrier(threads);
            List<Future<?>> fs = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                fs.add(ex.submit(() -> {
                    largada.await();
                    return totem.gerarCodigoAcesso(new GerarCodigoAcessoRequest(u, admin, 60));
                }));
            }
            for (Future<?> f : fs) f.get(30, TimeUnit.SECONDS);
            assertEquals(1, banco.queryForObject("SELECT count(*) FROM codigo_acesso_apenado WHERE status = 'ATIVO' AND fk_usuario_id_usuario = ?", Integer.class, u));
        }
        ex.shutdownNow();
    }

    @Test
    @DisplayName("B13: gerar codigo durante uma etapa 2 em curso nao apaga o USADO de quem ja entrou")
    void gerarDuranteEtapa2() throws Exception {
        Long u = apenado("Titular", "FOTO-TITULAR");
        Long idCodigo = codigo(u, "773001", "1 hour");
        demora(2000);
        ExecutorService ex = Executors.newFixedThreadPool(2);
        Future<HttpResponse<String>> etapa2 = ex.submit(() -> etapa2("773001"));
        Thread.sleep(700);
        totem.gerarCodigoAcesso(new GerarCodigoAcessoRequest(u, admin, 60));
        HttpResponse<String> r = etapa2.get(30, TimeUnit.SECONDS);
        ex.shutdownNow();

        // Quem chegou primeiro vale: ou a etapa 2 consumiu (USADO, com token), ou o codigo foi cancelado e ela recusou.
        if (r.statusCode() == 200) {
            assertEquals("USADO", status(idCodigo));
            assertTrue(r.body().contains("token"), r.body());
        } else {
            assertEquals("CANCELADO", status(idCodigo));
            assertEquals(400, r.statusCode(), r.body());
            assertTrue(!r.body().contains("tokenSessao\":\"e"), r.body());
        }
        assertEquals(1, banco.queryForObject("SELECT count(*) FROM codigo_acesso_apenado WHERE status = 'ATIVO' AND fk_usuario_id_usuario = ?", Integer.class, u));
    }

    @Test
    @DisplayName("B13: codigo vencido deixa de ficar ATIVO")
    void vencidoViraExpirado() {
        Long u = apenado("Titular", "FOTO-TITULAR");
        Long vencido = codigo(u, "774001", "-1 minute");

        DomainException e = assertThrows(DomainException.class, () -> totem.validarCodigoEtapa1(new ValidarCodigoEtapa1Request("774001", null)));

        assertEquals("INVALID_OR_EXPIRED_CODE", e.getCode());
        assertEquals("EXPIRADO", status(vencido));
        Map<String, Object> outro = banco.queryForMap("SELECT count(*) AS n FROM codigo_acesso_apenado WHERE status = 'ATIVO' AND data_expiracao < now()");
        assertEquals(0L, outro.get("n"));
    }
}
