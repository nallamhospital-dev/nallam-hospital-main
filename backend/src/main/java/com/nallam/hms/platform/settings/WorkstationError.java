package com.nallam.hms.platform.settings;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum WorkstationError implements ErrorCode {
  ALREADY_REGISTERED(
      HttpStatus.CONFLICT,
      "This computer is already registered. Revoke it first to register it again."),
  ROLES_REQUIRED(
      HttpStatus.UNPROCESSABLE_CONTENT, "Choose at least one active role that works here.");

  private final HttpStatus status;
  private final String messageTemplate;

  WorkstationError(HttpStatus status, String messageTemplate) {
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
