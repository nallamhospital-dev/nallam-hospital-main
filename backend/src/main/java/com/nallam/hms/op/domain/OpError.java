package com.nallam.hms.op.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum OpError implements ErrorCode {
  UNKNOWN_PATIENT(HttpStatus.UNPROCESSABLE_CONTENT, "No such patient."),
  DOCTOR(HttpStatus.UNPROCESSABLE_CONTENT, "Choose a doctor who sees OP patients today."),
  REGISTRATION_FEE(
      HttpStatus.UNPROCESSABLE_CONTENT, "Collect the registration fee before the first visit."),
  ALREADY_WAITING(
      HttpStatus.CONFLICT, "This patient already has an open visit with %s today (token %s)."),
  STATE(HttpStatus.CONFLICT, "This visit is %s."),
  FEE_PENDING(HttpStatus.CONFLICT, "The consultation fee is not paid yet."),
  NOT_YOUR_PATIENT(HttpStatus.FORBIDDEN, "This patient is in another doctor's queue."),
  NO_DOCTOR_PROFILE(
      HttpStatus.FORBIDDEN, "Your login is not linked to a doctor. Ask the administrator."),
  VITALS(HttpStatus.UNPROCESSABLE_CONTENT, "%s."),
  REASON(HttpStatus.UNPROCESSABLE_CONTENT, "Give a reason."),
  LOCKED(HttpStatus.CONFLICT, "The case sheet is completed and locked."),
  PRESCRIPTION(HttpStatus.UNPROCESSABLE_CONTENT, "Prescription line %s: %s."),
  INVESTIGATION(HttpStatus.UNPROCESSABLE_CONTENT, "Test line %s: %s."),
  FOLLOW_UP(HttpStatus.UNPROCESSABLE_CONTENT, "The follow-up date cannot be in the past."),
  DIAGNOSIS(HttpStatus.UNPROCESSABLE_CONTENT, "Write the diagnosis before completing."),
  CHANGED(HttpStatus.CONFLICT, "This changed a moment ago. Reload and try again.");

  private final HttpStatus status;
  private final String messageTemplate;

  OpError(HttpStatus status, String messageTemplate) {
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
