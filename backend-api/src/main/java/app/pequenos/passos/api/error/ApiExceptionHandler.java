package app.pequenos.passos.api.error;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Converts every error into a {@link ProblemDetail} with a {@code code} property.
 *
 * <p>Framework errors (bad JSON, missing parameters, unknown routes, unsupported methods...) are
 * handled by {@link ResponseEntityExceptionHandler}, which maps each one to its proper 4xx status;
 * {@link #handleExceptionInternal} adds the {@code HTTP_<status>} code to them.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final String VALIDATION_FAILED = "VALIDATION_FAILED";

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> handleApiException(ApiException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                exception.getStatus(), exception.getMessage());
        problem.setTitle("Não foi possível concluir a solicitação.");
        problem.setProperty("code", exception.getCode());
        exception.getProperties().forEach(problem::setProperty);
        return ResponseEntity.status(exception.getStatus()).body(problem);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpectedException(Exception exception) {
        // Only the exception is logged: never the request body, headers, tokens or personal data.
        LOGGER.error("Unexpected error while handling request", exception);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Ocorreu um erro interno. Tente novamente mais tarde.");
        problem.setTitle("Erro interno.");
        problem.setProperty("code", "INTERNAL_ERROR");
        return ResponseEntity.internalServerError().body(problem);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // Only field names are exposed: rejected values may contain passwords or e-mails.
        List<String> fields = exception.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getField)
                .distinct()
                .toList();
        return validationFailed(exception, headers, status, request, fields);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException exception, HttpHeaders headers, HttpStatusCode status,
            WebRequest request) {
        List<String> fields = exception.getParameterValidationResults().stream()
                .map(result -> result.getMethodParameter().getParameterName())
                .distinct()
                .toList();
        return validationFailed(exception, headers, status, request, fields);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body,
            HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(
                exception, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            problem.setProperty("code", "HTTP_" + response.getStatusCode().value());
        }
        if (response != null && response.getStatusCode().is5xxServerError()) {
            LOGGER.error("Unexpected framework error while handling request", exception);
        }
        return response;
    }

    private ResponseEntity<Object> validationFailed(Exception exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request, List<String> fields) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "Os dados enviados são inválidos.");
        problem.setTitle("Não foi possível concluir a solicitação.");
        problem.setProperty("code", VALIDATION_FAILED);
        problem.setProperty("fields", fields);
        return handleExceptionInternal(exception, problem, headers, status, request);
    }
}
