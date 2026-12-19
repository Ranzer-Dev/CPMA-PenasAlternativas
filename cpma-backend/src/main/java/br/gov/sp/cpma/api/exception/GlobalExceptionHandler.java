package br.gov.sp.cpma.api.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.ArrayList;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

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

    /**
     * Excecoes do Spring MVC que ja trazem o status HTTP correto (rota
     * inexistente 404, metodo nao suportado 405, tipo de conteudo 415).
     * Sem este handler elas cairiam no generico e virariam 500.
     */
    @ExceptionHandler({
            NoResourceFoundException.class,
            HttpRequestMethodNotSupportedException.class,
            HttpMediaTypeNotSupportedException.class
    })
    public ResponseEntity<StandardApiError> handleSpringErrorResponse(Exception ex) {
        ErrorResponse errorResponse = (ErrorResponse) ex;
        HttpStatus status = HttpStatus.valueOf(errorResponse.getStatusCode().value());
        StandardApiError apiError = new StandardApiError(
                status.value(),
                status.name(),
                errorResponse.getBody().getDetail()
        );
        return ResponseEntity.status(status).body(apiError);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<StandardApiError> handleGenericException(Exception ex) {
        StandardApiError apiError = new StandardApiError(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "INTERNAL_SERVER_ERROR",
                ex.getMessage() != null ? ex.getMessage() : "Ocorreu um erro interno inesperado no servidor."
        );
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(apiError);
    }
}
