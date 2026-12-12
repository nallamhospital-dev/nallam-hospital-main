package com.nallam.hms.common.orders.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum OrderError implements ErrorCode {
  NO_LINES(HttpStatus.UNPROCESSABLE_CONTENT, "Add at least one medicine, test or service."),
  TOO_MANY_LINES(HttpStatus.UNPROCESSABLE_CONTENT, "An order can have at most 100 lines."),
  BAD_LINE(HttpStatus.UNPROCESSABLE_CONTENT, "Line %s: %s."),
  BAD_ORDER(HttpStatus.UNPROCESSABLE_CONTENT, "The order is incomplete: %s."),
  UNKNOWN_PATIENT(HttpStatus.UNPROCESSABLE_CONTENT, "No such patient."),
  INVALID_STATE(HttpStatus.CONFLICT, "This line is %s, so it cannot become %s."),
  CHANGED(HttpStatus.CONFLICT, "This order changed a moment ago. Reload and try again.");

  private final HttpStatus status;
  private final String messageTemplate;

  OrderError(HttpStatus status, String messageTemplate) {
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
