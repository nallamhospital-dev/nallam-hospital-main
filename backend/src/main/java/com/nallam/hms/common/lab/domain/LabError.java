package com.nallam.hms.common.lab.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum LabError implements ErrorCode {
  NOT_SET_UP(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "A lab test here has no sample and report details. Ask the admin to complete it in Lab Tests."),
  PRESCRIPTION_NEEDED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Attach the outside prescription (photo, scan or the WhatsApp copy)."),
  PRESCRIPTION_GONE(
      HttpStatus.UNPROCESSABLE_CONTENT, "Attach the prescription again; it is not this patient's."),
  NO_SELF_REQUEST(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "%s cannot be done on a self request; a doctor's prescription is needed."),
  CONSENT(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Fill the consent for %s: who counselled, counselling done and signed form received."),
  CONSENT_STATE(HttpStatus.CONFLICT, "This visit is not waiting for a consent form."),
  UNKNOWN_PATIENT(HttpStatus.UNPROCESSABLE_CONTENT, "No such patient."),
  NOT_CLEARED(
      HttpStatus.CONFLICT,
      "Do not collect this sample: %s. Send the patient to the main counter first."),
  WRONG_LABEL(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "This label does not belong to this patient. Check the tube."),
  NO_CALL(HttpStatus.CONFLICT, "Only a waiting counter token can be called."),
  CHANGED(HttpStatus.CONFLICT, "This visit changed a moment ago. Reload and try again."),
  NOT_COLLECTED(HttpStatus.CONFLICT, "Tube %s is not collected yet."),
  NOT_RECEIVED(HttpStatus.CONFLICT, "Receive tube %s in the lab first."),
  REJECT_REASON(HttpStatus.UNPROCESSABLE_CONTENT, "Give the reason for rejecting the sample."),
  RESULT_MISSING(HttpStatus.UNPROCESSABLE_CONTENT, "Enter a result for %s."),
  RESULT_BAD(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "%s: enter a plain number, for example 13.5 (up to 4 decimals)."),
  BILL_GOING(
      HttpStatus.CONFLICT,
      "The bill of this visit is being cancelled, so no results can be saved."),
  RESULT_ROWS(HttpStatus.UNPROCESSABLE_CONTENT, "Results do not match this test's rows. Reload."),
  REASON(HttpStatus.UNPROCESSABLE_CONTENT, "Give the reason for correcting the result."),
  RELEASED(HttpStatus.CONFLICT, "%s is already verified; change it only by an amendment."),
  NOT_ENTERED(HttpStatus.CONFLICT, "Enter the results first."),
  NOT_SIGNATORY(
      HttpStatus.FORBIDDEN, "Only an authorised signatory (doctor) can verify this result."),
  OWN_ENTRY(
      HttpStatus.CONFLICT, "You entered or corrected these results; another doctor must verify."),
  CALL_NEEDED(
      HttpStatus.CONFLICT,
      "Critical value: phone the doctor and log the call (read back) before verifying."),
  NOT_CRITICAL(HttpStatus.CONFLICT, "This test has no critical value to report by phone."),
  READ_BACK(HttpStatus.UNPROCESSABLE_CONTENT, "Tick read back: the doctor must repeat the value."),
  CALL_TO(HttpStatus.UNPROCESSABLE_CONTENT, "Enter who you spoke to or tried to reach."),
  PREGNANCY_SEX(HttpStatus.UNPROCESSABLE_CONTENT, "Only a female patient can be marked pregnant.");

  private final HttpStatus status;
  private final String messageTemplate;

  LabError(HttpStatus status, String messageTemplate) {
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
