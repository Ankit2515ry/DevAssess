package dev.devassess.platform.web;

import java.net.URI;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns exceptions into Problem Details responses (RFC 9457). The base class already knows the
 * exceptions Spring MVC itself throws; this class adds ours and the DevAssess fields.
 */
@RestControllerAdvice
class ProblemDetailsHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailsHandler.class);

    record InvalidField(String field, String message) {
    }

    private final ProblemDetailsFactory problems;

    ProblemDetailsHandler(ProblemDetailsFactory problems) {
        this.problems = problems;
    }

    @ExceptionHandler
    ResponseEntity<Object> handleApiException(ApiException ex, WebRequest request) {
        ProblemDetail problem = problems.create(ex.status(), ex.code(), ex.title(), ex.getMessage());
        return handleExceptionInternal(ex, problem, new HttpHeaders(), ex.status(), request);
    }

    /** No token, or a bad one. Reaches this class through {@link ApiSecurity}. */
    @ExceptionHandler
    ResponseEntity<Object> handleNotSignedIn(AuthenticationException ex, WebRequest request) {
        HttpStatus status = HttpStatus.UNAUTHORIZED;
        ProblemDetail problem = problems.create(status, "UNAUTHORIZED", null, "Please sign in.");
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    /** Signed in, but not allowed. Also thrown by @PreAuthorize. */
    @ExceptionHandler
    ResponseEntity<Object> handleNotAllowed(AccessDeniedException ex, WebRequest request) {
        HttpStatus status = HttpStatus.FORBIDDEN;
        ProblemDetail problem = problems.create(status, "FORBIDDEN", null, "You are not allowed to do this.");
        return handleExceptionInternal(ex, problem, new HttpHeaders(), status, request);
    }

    /** Everything nobody expected. The details go to the log only, never to the caller. */
    @ExceptionHandler
    ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        log.error("Unexpected error", ex);
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        ProblemDetail problem = problems.create(status, "INTERNAL_ERROR", null,
                "Something went wrong on our side. Please report the traceId.");
        return handleExceptionInternal(ex, problem, new HttpHeaders(), status, request);
    }

    /** Invalid request body. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<InvalidField> errors = ex.getBindingResult().getAllErrors().stream()
                .map(e -> new InvalidField(
                        e instanceof FieldError field ? field.getField() : e.getObjectName(),
                        e.getDefaultMessage()))
                .toList();
        return invalid(ex, errors, headers, status, request);
    }

    /** Invalid query parameter, path variable or header. */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<InvalidField> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(e -> new InvalidField(
                                e instanceof FieldError field ? field.getField()
                                        : result.getMethodParameter().getParameterName(),
                                e.getDefaultMessage())))
                .toList();
        return invalid(ex, errors, headers, status, request);
    }

    private ResponseEntity<Object> invalid(Exception ex, List<InvalidField> errors, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        ProblemDetail problem = problems.create(status, "VALIDATION_FAILED", "Validation failed",
                "The request has invalid values.");
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    /** Every error passes through here: Spring MVC's own ones have no code yet. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, status, request);
        return complete(response, status, request);
    }

    private ResponseEntity<Object> complete(ResponseEntity<Object> response, HttpStatusCode status,
            WebRequest request) {
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            if (problem.getProperties() == null || !problem.getProperties().containsKey("code")) {
                problems.enrich(problem, ProblemDetailsFactory.codeFor(status));
            }
            if (problem.getInstance() == null && request instanceof ServletWebRequest servlet) {
                problem.setInstance(URI.create(servlet.getRequest().getRequestURI()));
            }
        }
        return response;
    }
}
