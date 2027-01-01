package com.urbanpulse.exception;

import com.urbanpulse.dto.ApiError;
import com.urbanpulse.tracing.RequestId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import com.urbanpulse.security.token.TokenIssuingUnavailableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;

import javax.persistence.OptimisticLockException;
import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.stream.Collectors;

// Manejo centralizado de excepciones (ADR-005). Todas las respuestas de error
// respetan el contrato unificado ApiError y nunca exponen trazas internas al cliente.
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ImageStorageUnavailableException.class)
    public ResponseEntity<ApiError> handleImageStorageUnavailable(ImageStorageUnavailableException ex,
                                                                  HttpServletRequest request) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, "IMAGE_STORAGE_UNAVAILABLE",
                "Image storage unavailable", ex.getMessage(), request, null);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ResourceNotFoundException ex,
                                                   HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found",
                ex.getMessage(), request, null);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiError> handleAuthentication(AuthenticationException ex,
                                                         HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Authentication failed",
                "El correo o la contraseña no son válidos.", request, null);
    }

    // A public endpoint with an option that needs a session (e.g. the assignedToMe filter). Same body as
    // the 401 of SecurityConfiguration.
    @ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
    public ResponseEntity<ApiError> handleLoginRequired(AuthenticationCredentialsNotFoundException ex,
                                                        HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required",
                "Inicia sesión para continuar.", request, null);
    }

    // Authorization decided inside a controller (e.g. a role that cannot obtain an access token).
    // Same body as the 403 of SecurityConfiguration; without it the catch-all would answer 500.
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(AccessDeniedException ex,
                                                       HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, "FORBIDDEN", "Insufficient permissions",
                "Tu cuenta no tiene permiso para esta operación.", request, null);
    }

    // No JWT signing key configured: the rest of the monolith keeps working (ADR-17).
    @ExceptionHandler(TokenIssuingUnavailableException.class)
    public ResponseEntity<ApiError> handleTokenIssuingUnavailable(TokenIssuingUnavailableException ex,
                                                                  HttpServletRequest request) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, "TOKEN_ISSUING_UNAVAILABLE",
                "Access tokens unavailable",
                "Ahora mismo no se puede acceder a este servicio. Inténtalo más tarde.", request, null);
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<ApiError> handleDuplicateEmail(EmailAlreadyExistsException ex,
                                                         HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS", "Account already exists",
                "Ya existe una cuenta con ese correo.", request, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleDataConflict(DataIntegrityViolationException ex,
                                                        HttpServletRequest request) {
        log.warn("Conflicto de integridad de datos en {}: {}", request.getRequestURI(), ex.getMessage());
        return build(HttpStatus.CONFLICT, "DATA_CONFLICT", "Data conflict",
                "La operación entra en conflicto con datos existentes.", request, null);
    }

    @ExceptionHandler(InvalidTransitionException.class)
    public ResponseEntity<ApiError> handleInvalidTransition(InvalidTransitionException ex,
                                                            HttpServletRequest request) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_TRANSITION",
                "Invalid state transition", ex.getMessage(), request, null);
    }

    @ExceptionHandler(ReportTargetNotEligibleException.class)
    public ResponseEntity<ApiError> handleReportTargetNotEligible(ReportTargetNotEligibleException ex,
                                                                  HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "REPORT_TARGET_NOT_ELIGIBLE",
                "Report target not eligible", ex.getMessage(), request, null);
    }

    @ExceptionHandler(IncidentStateConflictException.class)
    public ResponseEntity<ApiError> handleIncidentStateConflict(IncidentStateConflictException ex,
                                                                HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "INCIDENT_STATE_CONFLICT",
                "Incident state conflict", ex.getMessage(), request, null);
    }

    // Somebody else changed the same data first (ADR-27). The JPA exception comes from explicit locks,
    // which Spring does not translate outside a repository.
    @ExceptionHandler({ConcurrencyFailureException.class, OptimisticLockException.class})
    public ResponseEntity<ApiError> handleConcurrentModification(Exception ex, HttpServletRequest request) {
        log.warn("Modificación concurrente en {}: {}", request.getRequestURI(), ex.getMessage());
        return build(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION", "Concurrent modification",
                "Otra persona acaba de cambiar estos datos. Vuelve a cargar la página y repite la acción.",
                request, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex,
                                                     HttpServletRequest request) {
        List<ApiError.FieldError> fieldErrors = ex.getBindingResult().getFieldErrors()
                .stream()
                .map(this::toFieldError)
                .collect(Collectors.toList());

        return build(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_ERROR",
                "Validation failed", "One or more fields contain invalid values.",
                request, fieldErrors);
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class, BindException.class})
    public ResponseEntity<ApiError> handleBadRequest(Exception ex, HttpServletRequest request) {
        String detail = "La solicitud contiene un parámetro o valor no válido.";
        if (ex instanceof IllegalArgumentException && ex.getMessage() != null) {
            detail = ex.getMessage();
        }
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Invalid request", detail, request, null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleUploadTooLarge(MaxUploadSizeExceededException ex,
                                                         HttpServletRequest request) {
        return build(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "File too large",
                "El archivo supera el máximo permitido de 10 MB.", request, null);
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MissingServletRequestPartException.class})
    public ResponseEntity<ApiError> handleMissingInput(Exception ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "MISSING_INPUT", "Missing request input",
                "Falta un parámetro o archivo obligatorio en la solicitud.", request, null);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiError> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex,
                                                                HttpServletRequest request) {
        return build(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Unsupported media type",
                "El formato de la solicitud no está soportado por este recurso.", request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGeneric(Exception ex,
                                                  HttpServletRequest request) {
        log.error("Excepción no controlada en el servidor [{} {}]: {}", request.getMethod(), request.getRequestURI(), ex.getMessage(), ex);
        // No se expone la excepción interna al cliente por seguridad
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "Internal server error", "An unexpected error occurred.",
                request, null);
    }

    private ApiError.FieldError toFieldError(FieldError error) {
        return new ApiError.FieldError(
                error.getField(),
                "INVALID_FIELD",
                error.getDefaultMessage());
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String code, String title,
                                           String detail, HttpServletRequest request,
                                           List<ApiError.FieldError> errors) {
        // 1. Reuse the X-Request-ID resolved by RequestIdFilter for this request (ADR-21),
        //    so ApiError.requestId matches the response header.
        String requestId = RequestId.from(request);

        ApiError error = new ApiError();
        error.setType("https://api.urbanpulse.com/problems/" + code.toLowerCase());
        error.setTitle(title);
        error.setStatus(status.value());
        error.setCode(code);
        error.setDetail(detail);
        error.setInstance(request.getRequestURI());
        error.setRequestId(requestId);
        error.setErrors(errors);

        // 2. The filter already set X-Request-ID on the response; add it here only when the
        //    filter did not run (e.g. unit tests without filters), to avoid a duplicate header.
        HttpHeaders headers = new HttpHeaders();
        if (request.getAttribute(RequestId.ATTRIBUTE) == null) {
            headers.set(RequestId.HEADER, requestId);
        }

        // 3. Devolver la respuesta HTTP con status, cabeceras y cuerpo JSON
        return ResponseEntity.status(status).headers(headers).body(error);
    }
}
