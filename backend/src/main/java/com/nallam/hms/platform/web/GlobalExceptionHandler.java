package com.nallam.hms.platform.web;

import com.nallam.hms.platform.api.error.CommonError;
import com.nallam.hms.platform.api.error.ErrorCode;
import com.nallam.hms.platform.api.error.HmsException;
import com.nallam.hms.platform.tracing.TraceIds;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

/**
 * Turns every failure into the one error body of docs/ai/08. Expected failures are not logged as
 * errors; unexpected ones are logged once here, with the trace id the user sees.
 */
@RestControllerAdvice
final class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  private final Clock clock;

  GlobalExceptionHandler(Clock clock) {
    this.clock = clock;
  }

  @ExceptionHandler(HmsException.class)
  ResponseEntity<ApiError> handleHms(HmsException ex) {
    return body(ex.code(), ex.getMessage(), List.of());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ApiError> handleInvalidBody(MethodArgumentNotValidException ex) {
    List<ApiError.FieldError> fields =
        ex.getBindingResult().getFieldErrors().stream()
            .map(e -> new ApiError.FieldError(e.getField(), e.getDefaultMessage()))
            .toList();
    return body(CommonError.VALIDATION_FAILED, null, fields);
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ApiError> handleInvalidParameters(HandlerMethodValidationException ex) {
    List<ApiError.FieldError> fields =
        ex.getParameterValidationResults().stream()
            .flatMap(
                result ->
                    result.getResolvableErrors().stream()
                        .map(
                            error ->
                                new ApiError.FieldError(
                                    result.getMethodParameter().getParameterName(),
                                    error.getDefaultMessage())))
            .toList();
    return body(CommonError.VALIDATION_FAILED, null, fields);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException ex) {
    return body(CommonError.BAD_REQUEST, null, List.of());
  }

  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<ApiError> handleNotSignedIn(AuthenticationException ex) {
    return body(CommonError.NOT_SIGNED_IN, null, List.of());
  }

  @ExceptionHandler(CsrfException.class)
  ResponseEntity<ApiError> handleCsrf(CsrfException ex) {
    log.warn("CSRF check failed traceId={}", TraceIds.current());
    return body(CommonError.SECURITY_CHECK_FAILED, null, List.of());
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ApiError> handleDenied(AccessDeniedException ex) {
    return body(CommonError.PERMISSION_DENIED, null, List.of());
  }

  @ExceptionHandler(OptimisticLockingFailureException.class)
  ResponseEntity<ApiError> handleStale(OptimisticLockingFailureException ex) {
    return body(CommonError.STALE_VERSION, null, List.of());
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiError> handleOther(Exception ex) {
    if (ex instanceof ErrorResponse framework) {
      return body(fromFrameworkStatus(framework.getStatusCode()), null, List.of());
    }
    log.error("Unexpected error traceId={}", TraceIds.current(), ex);
    return body(CommonError.INTERNAL_ERROR, null, List.of());
  }

  private static boolean callerAcceptsJson() {
    if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
      return true;
    }
    String accept = attrs.getRequest().getHeader(HttpHeaders.ACCEPT);
    if (accept == null || accept.isBlank()) {
      return true;
    }
    try {
      return MediaType.parseMediaTypes(accept).stream()
          .anyMatch(type -> type.isCompatibleWith(MediaType.APPLICATION_JSON));
    } catch (InvalidMediaTypeException ex) {
      return false;
    }
  }

  private static ErrorCode fromFrameworkStatus(HttpStatusCode status) {
    return switch (status.value()) {
      case 404 -> CommonError.NOT_FOUND;
      case 405 -> CommonError.METHOD_NOT_ALLOWED;
      case 415 -> CommonError.UNSUPPORTED_MEDIA_TYPE;
      case 429 -> CommonError.TOO_MANY_REQUESTS;
      default -> status.is4xxClientError() ? CommonError.BAD_REQUEST : CommonError.INTERNAL_ERROR;
    };
  }

  private ResponseEntity<ApiError> body(
      ErrorCode code, String message, List<ApiError.FieldError> fieldErrors) {
    if (!callerAcceptsJson()) {
      // An event stream or an image request cannot take the JSON body; the status and the
      // X-Trace-Id header still tell the caller what happened.
      return ResponseEntity.status(code.status()).build();
    }
    ApiError error =
        new ApiError(
            code.status().value(),
            code.name(),
            message != null ? message : code.message(),
            fieldErrors,
            TraceIds.current(),
            OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
    return ResponseEntity.status(code.status()).body(error);
  }
}
