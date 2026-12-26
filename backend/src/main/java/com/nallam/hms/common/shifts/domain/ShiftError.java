package com.nallam.hms.common.shifts.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum ShiftError implements ErrorCode {
  NO_OPEN_SHIFT(
      HttpStatus.UNPROCESSABLE_CONTENT, "Start your shift on My Shift before taking a payment."),
  ALREADY_RUNNING(
      HttpStatus.CONFLICT,
      "You already have a shift running. Close it (or wait for its handover) before starting another."),
  HANDOVER_WAITING(
      HttpStatus.CONFLICT,
      "Cash has been handed over to you. Count it and accept or reject it before you start."),
  CLOSE_FIRST(
      HttpStatus.CONFLICT,
      "Your own shift is still running. Close it first, then accept this cash and start your next shift with it."),
  BAD_COUNT(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Count each note or coin as a whole number, using only the values listed."),
  NOTE_REQUIRED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "The difference is more than ₹%s. Write a note explaining it."),
  HANDOVER_TO_SELF(HttpStatus.UNPROCESSABLE_CONTENT, "Hand the cash to someone else."),
  HANDOVER_PERSON(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "That person cannot run a shift. Pick someone from the list."),
  REJECT_NOTE(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Say why you reject the cash, for example the amount you counted."),
  INVALID_STATE(HttpStatus.CONFLICT, "This shift is %s, so this cannot be done now."),
  NOT_YOURS(HttpStatus.FORBIDDEN, "You can open only your own shifts."),
  NOT_YOUR_HANDOVER(HttpStatus.FORBIDDEN, "This cash was handed over to someone else."),
  VERIFY_OWN(HttpStatus.FORBIDDEN, "Someone else must verify your own shift."),
  UNKNOWN_SLOT(HttpStatus.UNPROCESSABLE_CONTENT, "Pick one of the shifts in the list."),
  BAD_RANGE(HttpStatus.BAD_REQUEST, "Pick a date range of at most 92 days, the start first."),
  CHANGED(HttpStatus.CONFLICT, "This shift changed a moment ago. Reload the page and try again.");

  private final HttpStatus status;
  private final String messageTemplate;

  ShiftError(HttpStatus status, String messageTemplate) {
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
