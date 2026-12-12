package com.nallam.hms.patient.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum PatientError implements ErrorCode {
  BIRTH_DATE_REQUIRED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Enter a date of birth (not in the future) or an age from 0 to 120."),
  POSSIBLE_DUPLICATE(
      HttpStatus.CONFLICT,
      "This patient may already be registered. Check the matches, then confirm it is a different person."),
  NOT_FOUND(HttpStatus.NOT_FOUND, "No patient has this Patient ID."),
  CHANGED(
      HttpStatus.CONFLICT,
      "Someone else changed this patient a moment ago. Reload to see their changes, then edit again.");

  private final HttpStatus status;
  private final String messageTemplate;

  PatientError(HttpStatus status, String messageTemplate) {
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
