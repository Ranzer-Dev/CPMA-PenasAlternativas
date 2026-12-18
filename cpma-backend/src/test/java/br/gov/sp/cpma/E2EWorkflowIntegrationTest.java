package br.gov.sp.cpma;

import br.gov.sp.cpma.api.dto.*;
import br.gov.sp.cpma.domain.entity.Administrador;
import br.gov.sp.cpma.domain.entity.Instituicao;
import br.gov.sp.cpma.domain.entity.TipoInstituicao;
import br.gov.sp.cpma.domain.entity.Usuario;
import br.gov.sp.cpma.domain.repository.AdministradorRepository;
import br.gov.sp.cpma.domain.repository.InstituicaoRepository;
import br.gov.sp.cpma.domain.repository.TipoInstituicaoRepository;
import br.gov.sp.cpma.domain.repository.UsuarioRepository;
import br.gov.sp.cpma.domain.service.PenaService;
import br.gov.sp.cpma.domain.service.RegistroTrabalhoService;
import br.gov.sp.cpma.domain.service.BiometriaClientService;
import br.gov.sp.cpma.domain.service.TokenService;
import org.springframework.boot.test.mock.mockito.MockBean;
import br.gov.sp.cpma.domain.service.TotemService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDate;

import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Tag("no-mutate")
@Transactional
@EnabledIf("isPostgresAvailable")
public class E2EWorkflowIntegrationTest {

    static boolean isPostgresAvailable() {
        try {
            DriverManager.setLoginTimeout(2);
            String url = System.getenv().getOrDefault("CPMA_DB_URL", "jdbc:postgresql://127.0.0.1:5432/cpma");
            String user = System.getenv().getOrDefault("CPMA_DB_USER", "postgres");
            String pass = System.getenv().getOrDefault("CPMA_DB_PASS", "postgres");
            try (Connection conn = DriverManager.getConnection(url, user, pass)) {
                return conn != null && !conn.isClosed();
            }
        } catch (Exception e) {
            return false;
        }
    }

    @Autowired
    private AdministradorRepository administradorRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private TipoInstituicaoRepository tipoInstituicaoRepository;

    @Autowired
    private InstituicaoRepository instituicaoRepository;

    @Autowired
    private PenaService penaService;

    @Autowired
    private RegistroTrabalhoService registroTrabalhoService;

    @Autowired
    private TotemService totemService;

    @Autowired
    private TokenService tokenService;

    // O servico facial nao roda nos testes: o rosto capturado confere.
    @MockBean
    private BiometriaClientService biometriaClientService;

    @Test
    @DisplayName("Deve executar fluxo E2E completo com caracteres especiais, acentuacao, token totem e presenca")
    void deveExecutarFluxoE2ECompletoComAcentuacao() {
        Administrador admin = new Administrador();
        admin.setNome("Dr. João da Conceição");
        admin.setCpf("32165498700");
        admin.setSenha("hash");
        admin.setNivelPermissao(2);
        Administrador adminSalvo = administradorRepository.save(admin);

        TipoInstituicao tipo = new TipoInstituicao();
        tipo.setTipo("Órgão Público");
        TipoInstituicao tipoSalvo = tipoInstituicaoRepository.save(tipo);

        Instituicao inst = new Instituicao();
        inst.setNome("Secretaria de Ação Social de Votorantim");
        inst.setCidade("Votorantim");
        inst.setUf("SP");
        inst.setTipo(tipoSalvo);
        Instituicao instSalva = instituicaoRepository.save(inst);

        Usuario user = new Usuario();
        user.setNome("Sebastião Alcântara de Oliveira");
        user.setCpf("78912345600");
        user.setCodigo("APN-E2E-001");
        user.setFoto("foto_cadastrada_base64");
        user.setAdministrador(adminSalvo);
        Usuario userSalvo = usuarioRepository.save(user);

        CadastroPenaRequest penaReq = new CadastroPenaRequest();
        penaReq.setUsuarioId(userSalvo.getIdUsuario());
        penaReq.setInstituicaoId(instSalva.getIdInstituicao());
        penaReq.setTipoPena("Prestação de Serviços à Comunidade");
        penaReq.setDataInicio(LocalDate.now());
        penaReq.setHorasTotais(80);
        penaReq.setHorasSemanais(8);
        PenaResponse penaResp = penaService.cadastrar(penaReq);
        assertNotNull(penaResp.getIdPena());

        CadastroRegistroTrabalhoRequest regReq = new CadastroRegistroTrabalhoRequest();
        regReq.setPenaId(penaResp.getIdPena());
        regReq.setInstituicaoId(instSalva.getIdInstituicao());
        regReq.setDataTrabalho(LocalDate.now());
        regReq.setHorasCumpridas(4.0);
        regReq.setAtividades("Revitalização da praça central");
        RegistroTrabalhoResponse regResp = registroTrabalhoService.registrar(regReq);
        assertNotNull(regResp.getIdRegistro());

        ResumoCumprimentoResponse resumo = registroTrabalhoService.obterResumo(penaResp.getIdPena());
        assertEquals(80, resumo.getHorasTotais());
        assertEquals(4.0, resumo.getHorasCumpridas(), 0.001);
        assertEquals(76.0, resumo.getHorasRestantes(), 0.001);
        assertEquals(5.0, resumo.getPercentualConcluido(), 0.001);

        GerarCodigoAcessoRequest codReq = new GerarCodigoAcessoRequest();
        codReq.setUsuarioId(userSalvo.getIdUsuario());
        codReq.setAdminId(adminSalvo.getIdAdmin());
        codReq.setMinutosValidade(60);
        CodigoAcessoResponse codResp = totemService.gerarCodigoAcesso(codReq);
        assertEquals(6, codResp.getCodigo().length());
        assertEquals("ATIVO", codResp.getStatus());

        ValidarCodigoEtapa1Request etapa1 = new ValidarCodigoEtapa1Request();
        etapa1.setCodigo(codResp.getCodigo());
        ValidarCodigoEtapa1Response etapa1Resp = totemService.validarCodigoEtapa1(etapa1);
        assertTrue(etapa1Resp.isEtapaBiometriaObrigatoria());
        assertEquals(userSalvo.getNome(), etapa1Resp.getUsuarioNome());

        when(biometriaClientService.compararFaces("foto_capturada_base64", "foto_cadastrada_base64", 0.65))
                .thenReturn(new BiometriaClientService.BiometriaCompareResult(true, 0.93));
        ValidarBiometriaEtapa2Request etapa2 = new ValidarBiometriaEtapa2Request();
        etapa2.setCodigo(codResp.getCodigo());
        etapa2.setFotoCapturadaBase64("foto_capturada_base64");
        ValidarAcessoResponse valResp = totemService.validarBiometriaEtapa2(etapa2);
        assertTrue(valResp.isSucesso());
        assertEquals(userSalvo.getNome(), valResp.getUsuarioNome());

        Claims sessao = tokenService.validarToken(valResp.getTokenSessao());
        assertEquals("APENADO_SESSION", sessao.get("type"));
        assertEquals(userSalvo.getIdUsuario(), ((Number) sessao.get("usuarioId")).longValue());
    }
}
