package br.gov.sp.cpma;

import br.gov.sp.cpma.domain.service.SaudeDoBanco;
import br.gov.sp.cpma.api.controller.RegistroTrabalhoController;
import br.gov.sp.cpma.api.controller.TotemController;
import br.gov.sp.cpma.api.controller.UsuarioController;
import br.gov.sp.cpma.domain.repository.LogAcessoApenadoRepository;
import br.gov.sp.cpma.domain.service.RegistroTrabalhoService;
import br.gov.sp.cpma.domain.service.TotemService;
import br.gov.sp.cpma.domain.service.UsuarioService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Rotas que nenhum cliente (painel do Delegado ou Totem) chama foram removidas.
 * /totem/validar-codigo era o caso grave: emitia o token de sessao do apenado
 * so com o codigo, sem a verificacao facial do 2FA.
 */
@WebMvcTest({TotemController.class, RegistroTrabalhoController.class, UsuarioController.class,
        br.gov.sp.cpma.api.controller.PenaController.class, br.gov.sp.cpma.api.controller.InstituicaoController.class})
@TotemDeTeste
public class RotasRemovidasTest {

    private static final String CHAVE_TERMINAL = TotemDeTeste.CHAVE;

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private TotemService totemService;

    @MockBean
    private SaudeDoBanco saudeDoBanco;

    @MockBean
    private RegistroTrabalhoService registroTrabalhoService;

    @MockBean
    private UsuarioService usuarioService;

    @MockBean
    private br.gov.sp.cpma.domain.service.PenaService penaService;

    @MockBean
    private br.gov.sp.cpma.domain.service.InstituicaoService instituicaoService;

    @MockBean
    private br.gov.sp.cpma.domain.service.FotoDoApenado fotoDoApenado;

    @MockBean
    private LogAcessoApenadoRepository logAcessoRepository;

    @ParameterizedTest(name = "{0} {1} nao existe mais")
    @CsvSource({
            "POST, /totem/validar-codigo",
            "POST, /totem/token",
            "POST, /registros-trabalho/lote",
            "GET,  /registros-trabalho/pena/1/ultimo",
            "GET,  /usuarios/cpf/12345678909"
    })
    void rotaRemovidaRespondeNaoEncontrada(String metodo, String caminho) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(metodo), caminho)
                        .header("X-Totem-Terminal-Key", CHAVE_TERMINAL)
                        .with(req -> {
                            req.setRemoteAddr("127.0.0.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
    }

    /** B97: GET sem chamador sai; onde a mesma rota tem PUT ou DELETE, o GET e 405. */
    @ParameterizedTest(name = "GET {0} nao existe mais ({1})")
    @CsvSource({
            "/penas/1,                              405",
            "/instituicoes/1,                       405",
            "/registros-trabalho/pena/1/resumo,     404",
            "/registros-trabalho/pena/1/mes/2026/3, 404"
    })
    void getSemChamadorSaiu(String caminho, int status) throws Exception {
        mockMvc.perform(request(HttpMethod.GET, caminho)).andExpect(status().is(status));
    }
}
