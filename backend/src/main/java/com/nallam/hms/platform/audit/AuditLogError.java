package com.nallam.hms.platform.audit;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum AuditLogError implements ErrorCode {
  BAD_RANGE(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Choose a From date on or before the To date, at most %s days apart."),
  EXPORT_TOO_LARGE(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "%s entries match; an export can hold %s. Narrow the dates or add a filter.");

  private final HttpStatus status;
  private final String messageTemplate;

  AuditLogError(HttpStatus status, String messageTemplate) {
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
