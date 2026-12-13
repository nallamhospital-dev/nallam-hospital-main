package com.nallam.hms.store.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum StoreError implements ErrorCode {
  SUPPLIER(HttpStatus.UNPROCESSABLE_CONTENT, "Choose the supplier."),
  INVOICE(HttpStatus.UNPROCESSABLE_CONTENT, "Enter the invoice number and date (not after today)."),
  DUPLICATE_INVOICE(HttpStatus.CONFLICT, "This supplier's invoice %s is already received."),
  DOCS(HttpStatus.UNPROCESSABLE_CONTENT, "Say when the invoice copy will be uploaded."),
  NO_LINES(HttpStatus.UNPROCESSABLE_CONTENT, "Add at least one item."),
  TOO_MANY_LINES(HttpStatus.UNPROCESSABLE_CONTENT, "A bill can have at most 200 lines."),
  LINE(HttpStatus.UNPROCESSABLE_CONTENT, "Line %s: %s."),
  NOT_PENDING(HttpStatus.CONFLICT, "This receipt is %s."),
  SAME_PLACE(HttpStatus.UNPROCESSABLE_CONTENT, "Stock must go to another place."),
  BATCH(HttpStatus.UNPROCESSABLE_CONTENT, "Line %s: %s."),
  REASON(HttpStatus.UNPROCESSABLE_CONTENT, "Choose a reason and describe what happened."),
  SAME_QTY(HttpStatus.UNPROCESSABLE_CONTENT, "The counted quantity is the same as the system's."),
  PLACE(HttpStatus.FORBIDDEN, "You cannot correct stock at this place.");

  private final HttpStatus status;
  private final String messageTemplate;

  StoreError(HttpStatus status, String messageTemplate) {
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
