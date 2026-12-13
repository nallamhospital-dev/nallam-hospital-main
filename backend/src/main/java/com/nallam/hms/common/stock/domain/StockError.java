package com.nallam.hms.common.stock.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum StockError implements ErrorCode {
  BAD_QTY(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "A movement is either in or out, more than 0 and at most 1,00,000."),
  NOT_ENOUGH(
      HttpStatus.UNPROCESSABLE_CONTENT, "Only %s in stock of this batch here; cannot take out %s."),
  BATCH_OF_OTHER_ITEM(HttpStatus.UNPROCESSABLE_CONTENT, "This batch belongs to another item."),
  UNKNOWN_BATCH(HttpStatus.UNPROCESSABLE_CONTENT, "No such batch."),
  QUARANTINED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "This batch is quarantined; release it before it moves on."),
  BAD_BATCH(HttpStatus.UNPROCESSABLE_CONTENT, "Enter a batch number of 1 to 40 characters.");

  private final HttpStatus status;
  private final String messageTemplate;

  StockError(HttpStatus status, String messageTemplate) {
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
