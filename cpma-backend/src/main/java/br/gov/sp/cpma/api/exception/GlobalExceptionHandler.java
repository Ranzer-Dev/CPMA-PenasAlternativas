package br.gov.sp.cpma.api.exception;

import br.gov.sp.cpma.domain.service.UsuarioService;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<StandardApiError> handleValidationException(MethodArgumentNotValidException ex) {
        List<FieldErrorDetail> fieldErrors = new ArrayList<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.add(new FieldErrorDetail(error.getField(), error.getDefaultMessage()));
        }

        StandardApiError apiError = new StandardApiError(
                HttpStatus.UNPROCESSABLE_ENTITY.value(),
                "VALIDATION_FAILED",
                "Dados fornecidos invalidos ou campos obrigatorios nao preenchidos.",
                fieldErrors
        );

        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(apiError);
    }

    /** JSON que nao da para ler: sintaxe quebrada ou data impossivel, como 2026-02-30. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<StandardApiError> handleCorpoIlegivel(HttpMessageNotReadableException ex) {
        for (Throwable causa = ex; causa != null; causa = causa.getCause()) {
            if (causa instanceof StreamConstraintsException) {
                // texto acima do limite do Jackson, quase sempre uma foto enorme: nao e erro de data (B46)
                return responder(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE",
                        "Pedido grande demais. Se houver foto, use uma menor (maximo de 2 MB).");
            }
        }
        StandardApiError apiError = new StandardApiError(
                HttpStatus.BAD_REQUEST.value(),
                "MALFORMED_REQUEST",
                "Dados em formato invalido. Confira as datas (aaaa-mm-dd)."
        );
        return ResponseEntity.badRequest().body(apiError);
    }

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<StandardApiError> handleDomainException(DomainException ex) {
        StandardApiError apiError = new StandardApiError(
                ex.getStatus().value(),
                ex.getCode(),
                ex.getMessage()
        );
        return ResponseEntity.status(ex.getStatus()).body(apiError);
    }

    /** Parametro da rota que nao da para converter, como /penas/abc. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<StandardApiError> handleParametroInvalido(MethodArgumentTypeMismatchException ex) {
        return responder(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", "Valor invalido para '" + ex.getName() + "'.");
    }

    /** Duas gravacoes do mesmo apenado ao mesmo tempo: a segunda perde, como o formulario desatualizado (B59). */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<StandardApiError> handleGravacaoConcorrente(ObjectOptimisticLockingFailureException ex) {
        return responder(HttpStatus.CONFLICT, "EDICAO_DESATUALIZADA", UsuarioService.EDICAO_DESATUALIZADA);
    }

    /** O banco recusou o dado. O motivo tecnico vai para o log; a resposta nunca mostra SQL. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<StandardApiError> handleIntegridade(DataIntegrityViolationException ex) {
        String estado = null;
        String restricao = null;
        for (Throwable causa = ex; causa != null; causa = causa.getCause()) {
            if (causa instanceof ConstraintViolationException violacao) {
                restricao = violacao.getConstraintName();
            }
            if (causa instanceof SQLException sql) {
                estado = sql.getSQLState();
            }
        }
        log.warn("Banco recusou o dado: SQLState {}, restricao {}", estado, restricao, ex);

        if ("23505".equals(estado)) {
            return responder(HttpStatus.CONFLICT, "DUPLICATE_RECORD", "Ja existe um cadastro com esses dados. Atualize a tela e confira.");
        }
        if ("23503".equals(estado)) {
            return responder(HttpStatus.CONFLICT, "RECORD_IN_USE", "Este item esta ligado a outros cadastros. Atualize a tela e confira.");
        }
        return responder(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_DATA", "Algum campo esta vazio, longo demais ou fora do permitido.");
    }

    /**
     * Excecoes do Spring MVC ({@link ErrorResponse}) ja trazem o status certo: rota inexistente 404, metodo 405,
     * tipo de conteudo 415, parametro ausente 400. As demais sao inesperadas: log completo e texto fixo na resposta.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<StandardApiError> handleGenericException(Exception ex) {
        if (ex instanceof ErrorResponse resposta) {
            HttpStatus status = HttpStatus.valueOf(resposta.getStatusCode().value());
            return responder(status, status.name(), resposta.getBody().getDetail());
        }
        log.error("Erro inesperado", ex);
        return responder(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "Ocorreu um erro interno inesperado no servidor.");
    }

    private static ResponseEntity<StandardApiError> responder(HttpStatus status, String codigo, String mensagem) {
        return ResponseEntity.status(status).body(new StandardApiError(status.value(), codigo, mensagem));
    }
}
