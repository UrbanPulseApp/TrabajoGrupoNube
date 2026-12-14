package com.urbanpulse.audit.exception;

import com.urbanpulse.audit.api.dto.ApiError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import javax.servlet.http.HttpServletRequest;
import javax.validation.ConstraintViolation;
import javax.validation.ConstraintViolationException;
import javax.validation.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// Centralized exception handling (ADR-06). Every error response follows the ApiError
// contract shared with the monolith and never exposes internal details to the client.
@RestControllerAdvice
public class GlobalExceptionHandler {

    public static final String REQUEST_ID_HEADER = "X-Request-ID";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // Accepted format for an incoming X-Request-ID; anything else is replaced by a new UUID
    // so that arbitrary client input never reaches response headers or logs (ADR-21).
    private static final Pattern VALID_REQUEST_ID = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ResourceNotFoundException ex,
                                                   HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found",
                ex.getMessage(), request, null);
    }

    // Bean validation of request bodies (@Valid) and bound query objects.
    // MethodArgumentNotValidException extends BindException, so both land here.
    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiError> handleValidation(BindException ex, HttpServletRequest request) {
        List<ApiError.FieldError> fieldErrors = ex.getBindingResult().getFieldErrors()
                .stream()
                .map(error -> new ApiError.FieldError(error.getField(), "INVALID_FIELD",
                        error.getDefaultMessage()))
                .collect(Collectors.toList());

        return validationError(fieldErrors, request);
    }

    // Bean validation of individual @RequestParam / @PathVariable values (@Validated controllers).
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(ConstraintViolationException ex,
                                                              HttpServletRequest request) {
        List<ApiError.FieldError> fieldErrors = ex.getConstraintViolations()
                .stream()
                .map(violation -> new ApiError.FieldError(lastNodeName(violation), "INVALID_FIELD",
                        violation.getMessage()))
                .collect(Collectors.toList());

        return validationError(fieldErrors, request);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ApiError> handleBadRequest(Exception ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Invalid request",
                "The request contains an invalid parameter or value.", request, null);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> handleMissingInput(MissingServletRequestParameterException ex,
                                                       HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "MISSING_INPUT", "Missing request input",
                "A required request parameter is missing.", request, null);
    }

    // Without this handler the catch-all below would turn a wrong HTTP method
    // (e.g. DELETE on the insert-only audit log) into a 500.
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex,
                                                           HttpServletRequest request) {
        return build(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "Method not allowed",
                "The HTTP method is not supported by this resource.", request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGeneric(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception [{} {}]: {}", request.getMethod(), request.getRequestURI(),
                ex.getMessage(), ex);
        // The internal exception is never exposed to the client.
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Internal server error",
                "An unexpected error occurred.", request, null);
    }

    private ResponseEntity<ApiError> validationError(List<ApiError.FieldError> fieldErrors,
                                                     HttpServletRequest request) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_ERROR", "Validation failed",
                "One or more fields contain invalid values.", request, fieldErrors);
    }

    private static String lastNodeName(ConstraintViolation<?> violation) {
        String name = null;
        for (Path.Node node : violation.getPropertyPath()) {
            name = node.getName();
        }
        return name;
    }

    // PROVISIONAL: the request id is resolved here only for error responses.
    // It will be replaced by the shared request-id filter from #112 (ADR-21), which will
    // set X-Request-ID on every response and in the logs; this handler will then reuse it.
    static String resolveRequestId(HttpServletRequest request) {
        String incoming = request.getHeader(REQUEST_ID_HEADER);
        if (incoming != null && VALID_REQUEST_ID.matcher(incoming).matches()) {
            return incoming;
        }
        return ApiError.newRequestId();
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String code, String title,
                                           String detail, HttpServletRequest request,
                                           List<ApiError.FieldError> errors) {
        String requestId = resolveRequestId(request);

        ApiError error = new ApiError();
        error.setType("https://api.urbanpulse.com/problems/" + code.toLowerCase());
        error.setTitle(title);
        error.setStatus(status.value());
        error.setCode(code);
        error.setDetail(detail);
        error.setInstance(request.getRequestURI());
        error.setRequestId(requestId);
        error.setErrors(errors);

        HttpHeaders headers = new HttpHeaders();
        headers.add(REQUEST_ID_HEADER, requestId);

        return ResponseEntity.status(status).headers(headers).body(error);
    }
}
