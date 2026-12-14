package com.nallam.hms.pharmacy.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum PharmacyError implements ErrorCode {
  NO_LINES(HttpStatus.UNPROCESSABLE_CONTENT, "Add at least one medicine."),
  TOO_MANY_LINES(HttpStatus.UNPROCESSABLE_CONTENT, "A bill can have at most 100 lines."),
  LINE(HttpStatus.UNPROCESSABLE_CONTENT, "Line %s: %s."),
  NOT_ENOUGH(HttpStatus.UNPROCESSABLE_CONTENT, "Line %s: only %s left on the pharmacy shelf."),
  NON_FEFO(
      HttpStatus.FORBIDDEN,
      "Line %s: sell the batch that expires first. Another batch needs the Admin or Owner."),
  UNKNOWN_PATIENT(HttpStatus.UNPROCESSABLE_CONTENT, "No such patient."),
  WALK_IN_PHONE(HttpStatus.UNPROCESSABLE_CONTENT, "The phone number must have 10 digits."),
  WALK_IN_PAYS(HttpStatus.UNPROCESSABLE_CONTENT, "A walk-in customer pays the full amount (₹%s)."),
  TOO_MUCH(HttpStatus.UNPROCESSABLE_CONTENT, "Only ₹%s is due."),
  PRESCRIPTION(HttpStatus.CONFLICT, "This prescription line is already dispensed or withdrawn."),
  NO_PHARMACY(HttpStatus.CONFLICT, "The Pharmacy stock place is missing or switched off."),
  STATE(HttpStatus.CONFLICT, "This bill is %s."),
  RETURN_LINE(HttpStatus.UNPROCESSABLE_CONTENT, "Return line %s: %s."),
  REASON(HttpStatus.UNPROCESSABLE_CONTENT, "Give a reason."),
  CANCEL_BLOCKED(HttpStatus.CONFLICT, "%s Use a return instead."),
  NOTHING_DUE(HttpStatus.CONFLICT, "No refund is due on this bill."),
  COUNT_DONE(HttpStatus.CONFLICT, "Today's stock count is already submitted."),
  COUNT_LINE(HttpStatus.UNPROCESSABLE_CONTENT, "%s: %s."),
  COUNT_STATE(HttpStatus.CONFLICT, "This count is %s."),
  CHANGED(HttpStatus.CONFLICT, "This changed a moment ago. Reload and try again.");

  private final HttpStatus status;
  private final String messageTemplate;

  PharmacyError(HttpStatus status, String messageTemplate) {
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
