package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.CadastroPenaRequest;
import br.gov.sp.cpma.api.dto.PenaResponse;
import br.gov.sp.cpma.domain.service.PenaService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Com o banco de verdade: envios simultaneos do mesmo cadastro criam uma pena so. */
@SpringBootTest
@Tag("no-mutate")
@EnabledIf("br.gov.sp.cpma.PostgresIntegrationTest#isPostgresAvailable")
class PenaIdempotenciaTest {

    private static final int ENVIOS = 8;

    @Autowired
    private PenaService penaService;
    @Autowired
    private JdbcTemplate banco;

    private Long admin;
    private Long tipo;
    private Long instituicao;
    private Long usuario;

    @BeforeEach
    void criarApenado() {
        String unico = UUID.randomUUID().toString();
        admin = inserir("INSERT INTO administrador (cpf, criado_em, nivel_permissao, nome, senha) VALUES (?, now(), 1, 'a', 'x') RETURNING id_admin", unico);
        tipo = inserir("INSERT INTO \"tipo_de_instituição\" (criado_em, tipo) VALUES (now(), ?) RETURNING id_tipo", unico);
        instituicao = inserir("INSERT INTO instituicao (criado_em, nome, tipo) VALUES (now(), 'i', ?) RETURNING id_instituicao", tipo);
        usuario = inserir("INSERT INTO usuario (cpf, codigo, criado_em, nome, fk_administrador_id_admin) VALUES (?, 'novo', now(), 'u', ?) RETURNING id_usuario", unico, admin);
    }

    @AfterEach
    void apagar() {
        banco.update("DELETE FROM pena WHERE fk_usuario_id_usuario = ?", usuario);
        banco.update("DELETE FROM usuario WHERE id_usuario = ?", usuario);
        banco.update("DELETE FROM instituicao WHERE id_instituicao = ?", instituicao);
        banco.update("DELETE FROM \"tipo_de_instituição\" WHERE id_tipo = ?", tipo);
        banco.update("DELETE FROM administrador WHERE id_admin = ?", admin);
    }

    @Test
    @DisplayName("Mesma chave ao mesmo tempo: uma pena, e o codigo do apenado avanca uma vez")
    void mesmaChaveCriaUmaPena() throws Exception {
        UUID chave = UUID.randomUUID();

        assertEquals(1, idsDosEnviosSimultaneos(() -> chave).size());
        assertEquals("1a", codigoDoApenado());
    }

    @Test
    @DisplayName("Chaves diferentes sao penas diferentes, cada uma com o seu codigo")
    void chavesDiferentesCriamPenasDiferentes() throws Exception {
        assertEquals(ENVIOS, idsDosEnviosSimultaneos(UUID::randomUUID).size());
        assertEquals("1h", codigoDoApenado());
    }

    private Set<Long> idsDosEnviosSimultaneos(java.util.function.Supplier<UUID> chave) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(ENVIOS);
        try {
            CountDownLatch largada = new CountDownLatch(1);
            List<Future<PenaResponse>> envios = new ArrayList<>();
            for (int i = 0; i < ENVIOS; i++) {
                envios.add(executor.submit(() -> {
                    largada.await();
                    return penaService.cadastrar(pedido(chave.get()));
                }));
            }
            largada.countDown();
            Set<Long> ids = new HashSet<>();
            for (Future<PenaResponse> envio : envios) {
                ids.add(envio.get(20, TimeUnit.SECONDS).getIdPena());
            }
            assertEquals(ids.size(), banco.queryForObject("SELECT count(*) FROM pena WHERE fk_usuario_id_usuario = ?", Integer.class, usuario));
            return ids;
        } finally {
            executor.shutdownNow();
        }
    }

    private CadastroPenaRequest pedido(UUID chave) {
        CadastroPenaRequest req = new CadastroPenaRequest();
        req.setChaveIdempotencia(chave);
        req.setUsuarioId(usuario);
        req.setInstituicaoId(instituicao);
        req.setTipoPena("PSC");
        req.setDataInicio(LocalDate.of(2026, 1, 10));
        req.setHorasSemanais(8);
        req.setHorasTotais(100);
        return req;
    }

    private String codigoDoApenado() {
        return banco.queryForObject("SELECT codigo FROM usuario WHERE id_usuario = ?", String.class, usuario);
    }

    private Long inserir(String sql, Object... valores) {
        return banco.queryForObject(sql, Long.class, valores);
    }
}
