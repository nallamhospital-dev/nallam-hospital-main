package com.nallam.hms.common.approvals.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum ApprovalError implements ErrorCode {
  REASON_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "Give a reason for the request."),
  REJECT_REASON(
      HttpStatus.UNPROCESSABLE_CONTENT, "Say why you reject it; the requester will see it."),
  OWN_REQUEST(HttpStatus.FORBIDDEN, "Someone else must decide your own request."),
  NOT_YOURS_TO_DECIDE(HttpStatus.FORBIDDEN, "You cannot decide this kind of request."),
  NOT_YOUR_REQUEST(HttpStatus.FORBIDDEN, "Only the person who asked can withdraw a request."),
  INVALID_STATE(HttpStatus.CONFLICT, "This request is already %s."),
  BAD_REQUEST(HttpStatus.UNPROCESSABLE_CONTENT, "The request is incomplete: %s."),
  CHANGED(HttpStatus.CONFLICT, "This request changed a moment ago. Reload the page.");

  private final HttpStatus status;
  private final String messageTemplate;

  ApprovalError(HttpStatus status, String messageTemplate) {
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
