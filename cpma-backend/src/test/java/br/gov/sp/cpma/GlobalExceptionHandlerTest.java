package br.gov.sp.cpma;

import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.exception.GlobalExceptionHandler;
import br.gov.sp.cpma.api.exception.StandardApiError;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(OutputCaptureExtension.class)
public class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("Deve capturar DomainException e retornar status e codigo correspondentes")
    void deveTratarDomainException() {
        DomainException ex = new DomainException("RESOURCE_NOT_FOUND", "Recurso nao localizado", HttpStatus.NOT_FOUND);

        ResponseEntity<StandardApiError> response = handler.handleDomainException(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(404, response.getBody().getStatus());
        assertEquals("RESOURCE_NOT_FOUND", response.getBody().getCode());
        assertEquals("Recurso nao localizado", response.getBody().getMessage());
    }

    @Test
    @DisplayName("Erro inesperado: 500 com texto fixo na resposta e a causa no log")
    void deveEsconderACausaERegistrarNoLog(CapturedOutput saida) {
        ResponseEntity<StandardApiError> response = handler.handleGenericException(new RuntimeException("insert into usuario"));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals("INTERNAL_SERVER_ERROR", response.getBody().getCode());
        assertEquals("Ocorreu um erro interno inesperado no servidor.", response.getBody().getMessage());
        assertTrue(saida.getAll().contains("insert into usuario"));
    }

    @ParameterizedTest(name = "SQLState {0} -> {1} {2}")
    @CsvSource({"23505, 409, DUPLICATE_RECORD", "23503, 409, RECORD_IN_USE", "22001, 422, INVALID_DATA", "23502, 422, INVALID_DATA"})
    void deveTraduzirARecusaDoBanco(String estado, int status, String codigo) {
        ResponseEntity<StandardApiError> response = handler.handleIntegridade(
                new DataIntegrityViolationException("insert into usuario", new SQLException("motivo", estado)));

        assertEquals(status, response.getStatusCode().value());
        assertEquals(codigo, response.getBody().getCode());
        assertFalse(response.getBody().getMessage().contains("insert"));
    }

    @Test
    @DisplayName("Deve capturar MethodArgumentNotValidException e retornar status 422 com lista de campos")
    void deveTratarMethodArgumentNotValidException() throws NoSuchMethodException {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "objetoTeste");
        bindingResult.addError(new FieldError("objetoTeste", "cpf", "CPF invalido"));
        bindingResult.addError(new FieldError("objetoTeste", "nome", "Nome obrigatorio"));

        MethodParameter parameter = new MethodParameter(this.getClass().getDeclaredMethod("metodoParaParametro", String.class), 0);
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(parameter, bindingResult);

        ResponseEntity<StandardApiError> response = handler.handleValidationException(ex);

        assertNotNull(response);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(422, response.getBody().getStatus());
        assertEquals("VALIDATION_FAILED", response.getBody().getCode());
        assertEquals(2, response.getBody().getErrors().size());
        assertEquals("cpf", response.getBody().getErrors().get(0).getField());
        assertEquals("CPF invalido", response.getBody().getErrors().get(0).getMessage());
    }

    public void metodoParaParametro(String valor) {}

    @Test
    @DisplayName("Rota inexistente responde 404, nao 500")
    void deveTratarRotaInexistenteComo404() {
        ResponseEntity<StandardApiError> response =
                handler.handleGenericException(new NoResourceFoundException(HttpMethod.POST, "totem/validar-codigo"));

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertEquals(404, response.getBody().getStatus());
        assertEquals("NOT_FOUND", response.getBody().getCode());
    }

    @Test
    @DisplayName("Metodo HTTP nao suportado responde 405, nao 500")
    void deveTratarMetodoNaoSuportadoComo405() {
        ResponseEntity<StandardApiError> response =
                handler.handleGenericException(new HttpRequestMethodNotSupportedException("DELETE"));

        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
        assertEquals("METHOD_NOT_ALLOWED", response.getBody().getCode());
    }

    @Test
    @DisplayName("B46: corpo grande demais vira 413 PAYLOAD_TOO_LARGE, e nao erro de datas")
    void corpoGrandeDemais() {
        var causa = new com.fasterxml.jackson.core.exc.StreamConstraintsException("String value length exceeds the maximum");
        var ex = new org.springframework.http.converter.HttpMessageNotReadableException("x", causa,
                new org.springframework.mock.http.MockHttpInputMessage(new byte[0]));

        ResponseEntity<StandardApiError> resposta = handler.handleCorpoIlegivel(ex);

        assertEquals(413, resposta.getStatusCode().value());
        assertEquals("PAYLOAD_TOO_LARGE", resposta.getBody().getCode());
        assertFalse(resposta.getBody().getMessage().contains("datas"));
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("B59: duas gravacoes do mesmo apenado ao mesmo tempo: a segunda responde 409 EDICAO_DESATUALIZADA")
    void gravacaoSimultanea() {
        var resposta = handler.handleGravacaoConcorrente(
                new org.springframework.orm.ObjectOptimisticLockingFailureException(br.gov.sp.cpma.domain.entity.Usuario.class, 7L));

        assertEquals(409, resposta.getStatusCode().value());
        assertEquals("EDICAO_DESATUALIZADA", resposta.getBody().getCode());
    }
}
