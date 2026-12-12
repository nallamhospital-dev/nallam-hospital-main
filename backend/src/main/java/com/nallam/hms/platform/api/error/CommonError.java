package com.nallam.hms.platform.api.error;

import org.springframework.http.HttpStatus;

/** Errors that are not tied to one module's business rules. */
public enum CommonError implements ErrorCode {
  BAD_REQUEST(HttpStatus.BAD_REQUEST, "The request could not be read."),
  VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Some fields need attention."),
  NOT_SIGNED_IN(HttpStatus.UNAUTHORIZED, "Please sign in."),
  PERMISSION_DENIED(HttpStatus.FORBIDDEN, "Not allowed."),
  SECURITY_CHECK_FAILED(
      HttpStatus.FORBIDDEN,
      "The page's security check has expired. Reload the page and try again."),
  NOT_FOUND(HttpStatus.NOT_FOUND, "Not found."),
  METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "This action is not supported here."),
  STALE_VERSION(HttpStatus.CONFLICT, "Someone else changed this. Reload and try again."),
  UNSUPPORTED_MEDIA_TYPE(
      HttpStatus.UNSUPPORTED_MEDIA_TYPE, "This kind of content is not accepted."),
  TOO_MANY_REQUESTS(
      HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Wait a minute and try again."),
  INTERNAL_ERROR(
      HttpStatus.INTERNAL_SERVER_ERROR,
      "Something went wrong. Please try again, and quote the reference if it happens again.");

  private final HttpStatus status;
  private final String messageTemplate;

  CommonError(HttpStatus status, String messageTemplate) {
    this.status = status;
    this.messageTemplate = messageTemplate;
  }

  @Override
  public HttpStatus status() {
    return status;
  }

  @Override
  public String messageTemplate() {
    return messageTemplate;
  }
}
