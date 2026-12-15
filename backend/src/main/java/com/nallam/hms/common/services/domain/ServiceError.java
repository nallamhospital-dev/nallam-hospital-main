package com.nallam.hms.common.services.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum ServiceError implements ErrorCode {
  UNKNOWN_PATIENT(HttpStatus.UNPROCESSABLE_CONTENT, "No such patient."),
  NO_LINES(HttpStatus.UNPROCESSABLE_CONTENT, "Choose at least one service."),
  BAD_LINE(HttpStatus.UNPROCESSABLE_CONTENT, "Line %s: %s."),
  REQUEST_GONE(
      HttpStatus.CONFLICT,
      "Line %s: an advised request is no longer waiting for a bill. Reload and try again."),
  NOT_READY(HttpStatus.CONFLICT, "%s. Send the patient to the main counter."),
  NOT_A_SERVICE(HttpStatus.CONFLICT, "This is not a service counter item."),
  NOT_WITHDRAWABLE(HttpStatus.CONFLICT, "Only a request that is not billed yet can be withdrawn."),
  WITHDRAW_REASON(HttpStatus.UNPROCESSABLE_CONTENT, "Give a reason for withdrawing the request."),
  BAD_RANGE(HttpStatus.UNPROCESSABLE_CONTENT, "Choose a period of at most 92 days.");

  private final HttpStatus status;
  private final String messageTemplate;

  ServiceError(HttpStatus status, String messageTemplate) {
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
