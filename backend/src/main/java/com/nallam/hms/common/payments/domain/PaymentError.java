package com.nallam.hms.common.payments.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum PaymentError implements ErrorCode {
  NO_PARTS(HttpStatus.UNPROCESSABLE_CONTENT, "Enter how the money was paid."),
  TOO_MANY_PARTS(HttpStatus.UNPROCESSABLE_CONTENT, "A receipt can be split into at most 4 parts."),
  BAD_AMOUNT(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Each amount must be more than ₹0 and at most ₹10,00,000, in rupees and paise."),
  REFERENCE_REQUIRED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Enter the transaction reference for the %s payment (4 to 40 letters or digits)."),
  TENDERED_SHORT(
      HttpStatus.UNPROCESSABLE_CONTENT, "The cash given is less than the amount. Short by ₹%s."),
  TENDERED_NOT_CASH(
      HttpStatus.UNPROCESSABLE_CONTENT, "Cash given and change apply only to cash payments."),
  REFUND_KIND(HttpStatus.UNPROCESSABLE_CONTENT, "Use a refund to pay money out."),
  CASH_REFUND_NEEDS_SHIFT(
      HttpStatus.UNPROCESSABLE_CONTENT, "A cash refund is paid from an open shift's drawer."),
  NOT_ENOUGH_CASH(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "The drawer has only ₹%s in cash. Refund by UPI or card, or less in cash."),
  FEE_NOT_SET(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "The registration fee is not set, so there is nothing to collect."),
  NO_FEE_DUE(HttpStatus.CONFLICT, "No registration fee is due for this patient."),
  FEE_AMOUNT(HttpStatus.UNPROCESSABLE_CONTENT, "Collect exactly the registration fee of ₹%s."),
  NOT_A_CASH_USER(
      HttpStatus.FORBIDDEN,
      "The registration fee is collected at the reception or billing counter.");

  private final HttpStatus status;
  private final String messageTemplate;

  PaymentError(HttpStatus status, String messageTemplate) {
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
