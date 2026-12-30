package com.nallam.hms.common.bills.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum BillError implements ErrorCode {
  NO_LINES(HttpStatus.UNPROCESSABLE_CONTENT, "Add at least one service or test."),
  TOO_MANY_LINES(HttpStatus.UNPROCESSABLE_CONTENT, "A bill can have at most 100 lines."),
  BAD_LINE(HttpStatus.UNPROCESSABLE_CONTENT, "Line %s: %s."),
  UNKNOWN_PATIENT(HttpStatus.UNPROCESSABLE_CONTENT, "No such patient."),
  OUTSIDE_DOCTOR(HttpStatus.UNPROCESSABLE_CONTENT, "Enter the outside doctor's name."),
  DOCTOR(HttpStatus.UNPROCESSABLE_CONTENT, "Choose the doctor who asked for this."),
  NO_DISCOUNT(HttpStatus.UNPROCESSABLE_CONTENT, "Discounts are given on IP bills only."),
  BAD_DISCOUNT(
      HttpStatus.UNPROCESSABLE_CONTENT, "The discount must be between 0 and the bill total."),
  DISCOUNT_REASON(HttpStatus.UNPROCESSABLE_CONTENT, "Give a reason for the discount."),
  DISCOUNT_WAITING(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "This discount needs approval first; take the payment after it is approved."),
  TOO_MUCH(HttpStatus.UNPROCESSABLE_CONTENT, "Only %s is due on this bill."),
  NOT_PAYABLE(HttpStatus.CONFLICT, "This bill is %s, so it cannot take a payment."),
  CANCEL_REASON(HttpStatus.UNPROCESSABLE_CONTENT, "Give a reason for cancelling the bill."),
  NOT_CANCELLABLE(HttpStatus.CONFLICT, "This bill is %s, so it cannot be cancelled."),
  NO_REFUND_DUE(HttpStatus.CONFLICT, "No refund is due on this bill."),
  SERVICE_DONE(
      HttpStatus.CONFLICT,
      "A service on this bill is already done, so the bill cannot be cancelled."),
  LAB_RESULTED(
      HttpStatus.CONFLICT,
      "A lab test on this bill already has results, so the bill cannot be cancelled."),
  REFUND_AMOUNT(HttpStatus.UNPROCESSABLE_CONTENT, "The refund must be exactly %s."),
  CREDIT(HttpStatus.UNPROCESSABLE_CONTENT, "Choose credit or emergency and give a reason."),
  CREDIT_STATE(
      HttpStatus.CONFLICT, "Only an unpaid balance of an open bill can go on credit, once."),
  BAD_RANGE(HttpStatus.UNPROCESSABLE_CONTENT, "Choose a period of at most 92 days."),
  CHANGED(HttpStatus.CONFLICT, "This bill changed a moment ago. Reload and try again.");

  private final HttpStatus status;
  private final String messageTemplate;

  BillError(HttpStatus status, String messageTemplate) {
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
