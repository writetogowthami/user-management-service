package com.example.usermanagementservice.exception;

import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.validation.FieldError;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.Comparator;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final int dependencyRetryAfterSeconds;

    public GlobalExceptionHandler(
            @Value("${app.dependencies.retry-after-seconds:30}") int dependencyRetryAfterSeconds
    ) {
        this.dependencyRetryAfterSeconds = Math.max(1, dependencyRetryAfterSeconds);
    }

    @ExceptionHandler(CallNotPermittedException.class)
    public ResponseEntity<ApiErrorResponse> handleCircuitOpen(CallNotPermittedException ex) {
        log.warn("Circuit breaker open: {}", ex.getMessage());
        return serviceUnavailable("dependency temporarily unavailable");
    }

    @ExceptionHandler(BulkheadFullException.class)
    public ResponseEntity<ApiErrorResponse> handleBulkheadFull(BulkheadFullException ex) {
        log.warn("Bulkhead saturated: {}", ex.getMessage());
        return serviceUnavailable("server busy, retry later");
    }

    @ExceptionHandler(IdempotencyPayloadConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleIdempotencyConflict(IdempotencyPayloadConflictException ex) {
        return buildError(ex.getMessage(), HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @ExceptionHandler(InternalAuthenticationServiceException.class)
    public ResponseEntity<ApiErrorResponse> handleInternalAuthentication(InternalAuthenticationServiceException ex) {
        if (TransientDatabaseFailureDetector.isTransientDatabaseFailure(ex)
                || TransientDatabaseFailureDetector.isTransientDatabaseFailure(ex.getCause())) {
            log.warn("Authentication path blocked by datastore outage: {}", ex.getMessage());
            return serviceUnavailable("authentication temporarily unavailable");
        }
        log.error("Authentication service error", ex);
        return buildError("authentication service error", HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiErrorResponse> handleDataAccess(DataAccessException ex) {
        if (TransientDatabaseFailureDetector.isTransientDatabaseFailure(ex)) {
            log.warn("Transient data access failure: {}", ex.getMessage());
            return serviceUnavailable("datastore temporarily unavailable");
        }
        log.error("Non-transient data access failure", ex);
        return buildError("internal server error", HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @ExceptionHandler(DuplicateEmailException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicateEmail(DuplicateEmailException ex) {
        return buildError(ex.getMessage(), HttpStatus.CONFLICT);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .sorted(Comparator.comparing(FieldError::getField).thenComparing(FieldError::getDefaultMessage))
                .map(this::formatFieldError)
                .collect(Collectors.joining("; "));
        return buildError(message, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException ex) {
        return buildError(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
        return buildError(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleMalformedPayload(HttpMessageNotReadableException ex) {
        return buildError("malformed request payload", HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiErrorResponse> handleBadCredentials(BadCredentialsException ex) {
        return buildError("invalid credentials", HttpStatus.UNAUTHORIZED);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception ex) {
        if (TransientDatabaseFailureDetector.isTransientDatabaseFailure(ex)) {
            log.warn("Transient failure surfaced as generic exception: {}", ex.getMessage());
            return serviceUnavailable("dependency temporarily unavailable");
        }
        log.error("Unhandled exception", ex);
        return buildError("internal server error", HttpStatus.INTERNAL_SERVER_ERROR);
    }

    private ResponseEntity<ApiErrorResponse> serviceUnavailable(String message) {
        ApiErrorResponse body = new ApiErrorResponse(message, HttpStatus.SERVICE_UNAVAILABLE.value(), Instant.now());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(dependencyRetryAfterSeconds))
                .body(body);
    }

    private ResponseEntity<ApiErrorResponse> buildError(String message, HttpStatus status) {
        ApiErrorResponse body = new ApiErrorResponse(message, status.value(), Instant.now());
        return ResponseEntity.status(status).body(body);
    }

    private String formatFieldError(FieldError fieldError) {
        return fieldError.getField() + ": " + fieldError.getDefaultMessage();
    }
}
