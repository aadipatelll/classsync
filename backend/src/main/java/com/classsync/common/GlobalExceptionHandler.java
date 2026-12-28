package com.classsync.common;

import com.classsync.common.ApiError.FieldError;
import com.fasterxml.jackson.databind.JsonMappingException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns every exception into an {@link ApiError}. The base class covers Spring MVC's own exceptions. */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String INVALID_FIELDS = "Some fields are invalid.";

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Object> handleApiException(ApiException e, HttpServletRequest request) {
        HttpHeaders headers = new HttpHeaders();
        if (e instanceof RateLimitedException limited) {
            headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(limited.retryAfter().toSeconds()));
        }
        ApiError body =
                ApiError.of(e.status(), e.code(), e.getMessage(), request.getRequestURI(), e.fieldErrors());
        return ResponseEntity.status(e.status()).headers(headers).body(body);
    }

    /** Raised by our own version check and by Hibernate's @Version check. Both mean the same thing to the user. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<Object> handleStaleVersion(HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, "COURSE_CHANGED", "This course was changed, please reload.", request);
    }

    /** Thrown by @PreAuthorize inside the controller layer, so Spring Security's own handler never sees it. */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Object> handleAccessDenied(HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have access to this resource.", request);
    }

    /** Spring Security's firewall checks header values lazily, so a malformed one can surface inside a controller. */
    @ExceptionHandler(RequestRejectedException.class)
    ResponseEntity<Object> handleRejectedByFirewall(HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "The request contains invalid characters.", request);
    }

    /** Log the details for us, but never send internals such as SQL or class names to the client. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception e, HttpServletRequest request) {
        log.error("Unexpected error", e);
        return respond(
                HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Something went wrong on our side.", request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldError> fields = e.getBindingResult().getFieldErrors().stream()
                .map(f -> new FieldError(f.getField(), f.getDefaultMessage()))
                .toList();
        return respond(status, "VALIDATION_FAILED", INVALID_FIELDS, fields, headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // When a method has constrained parameters, body errors arrive here too, already as field errors.
        List<FieldError> fields = e.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldError(
                                error instanceof org.springframework.validation.FieldError f
                                        ? f.getField()
                                        : result.getMethodParameter().getParameterName(),
                                error.getDefaultMessage())))
                .toList();
        return respond(status, "VALIDATION_FAILED", INVALID_FIELDS, fields, headers, request);
    }

    /** Name the field when a JSON value has the wrong type or format, for example "startTime": "9am". */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (e.getCause() instanceof JsonMappingException mapping && !mapping.getPath().isEmpty()) {
            String field = mapping.getPath().getLast().getFieldName();
            List<FieldError> fields = List.of(new FieldError(field, "has an invalid value"));
            return respond(status, "VALIDATION_FAILED", INVALID_FIELDS, fields, headers, request);
        }
        return respond(status, "MALFORMED_JSON", "The request body is not valid JSON.", List.of(), headers, request);
    }

    /** Everything else from Spring MVC: unknown path (404), wrong method (405), file too large (413)... */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        HttpStatus known = HttpStatus.resolve(status.value());
        String code = known == null ? "HTTP_" + status.value() : known.name();
        String message = body instanceof ProblemDetail problem && problem.getDetail() != null
                ? problem.getDetail()
                : "The request could not be processed.";
        return respond(status, code, message, List.of(), headers, request);
    }

    private ResponseEntity<Object> respond(HttpStatus status, String code, String message, HttpServletRequest request) {
        return ResponseEntity.status(status)
                .body(ApiError.of(status, code, message, request.getRequestURI(), List.of()));
    }

    private ResponseEntity<Object> respond(
            HttpStatusCode status,
            String code,
            String message,
            List<FieldError> fields,
            HttpHeaders headers,
            WebRequest request) {
        String path = ((ServletWebRequest) request).getRequest().getRequestURI();
        return ResponseEntity.status(status).headers(headers).body(ApiError.of(status, code, message, path, fields));
    }
}
