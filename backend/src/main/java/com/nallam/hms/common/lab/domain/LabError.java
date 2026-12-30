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
  NOT_RELEASED(HttpStatus.CONFLICT, "Only a verified report can be amended."),
  AMEND_REASON(HttpStatus.UNPROCESSABLE_CONTENT, "Give the reason for amending the report."),
  AMEND_NOTHING(HttpStatus.UNPROCESSABLE_CONTENT, "Change at least one value to amend the report."),
  REPORT_NOT_READY(
      HttpStatus.CONFLICT,
      "Some tests are still waiting; the report goes out when every test is verified."),
  BALANCE_DUE(HttpStatus.CONFLICT, "₹%s is due on this bill. Collect it before the hand-over."),
  HANDED_OVER(HttpStatus.CONFLICT, "This report is already handed over."),
  HAND_TO_NAME(HttpStatus.UNPROCESSABLE_CONTENT, "Enter the name of the person collecting."),
  LAB_HANDS_OVER(
      HttpStatus.FORBIDDEN, "A confidential report is handed over in person by the lab only."),
  COUNSELLING(
      HttpStatus.UNPROCESSABLE_CONTENT, "Post-test counselling must be done before the hand-over."),
  AUTHORISATION(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Someone else is collecting: see the patient's written authorisation first."),
  PORTAL_ID(HttpStatus.UNPROCESSABLE_CONTENT, "Enter the ID given by the government portal."),
  NOT_PENDING(HttpStatus.CONFLICT, "This case is not waiting to be reported."),
  STOCK_ITEM(HttpStatus.UNPROCESSABLE_CONTENT, "Choose an item from the lab's list."),
  STOCK_QTY(HttpStatus.UNPROCESSABLE_CONTENT, "Enter a quantity above zero (up to 2 decimals)."),
  STOCK_SHORT(HttpStatus.CONFLICT, "Only %s in the lab. Count the shelf if this is wrong."),
  STOCK_NOTE(HttpStatus.UNPROCESSABLE_CONTENT, "Say what happened."),
  STOCK_NOT_OPENED(HttpStatus.UNPROCESSABLE_CONTENT, "%s is not opened and tracked by days."),
  STOCK_LOT(HttpStatus.CONFLICT, "This lot is not expired stock of the lab."),
  COUNT_EMPTY(HttpStatus.UNPROCESSABLE_CONTENT, "Count at least one item."),
  COUNT_NO_LOT(
      HttpStatus.CONFLICT,
      "%s was never received by the lab. Confirm the delivery from the store first."),
  COUNT_REVIEWED(HttpStatus.CONFLICT, "This count is not waiting for a review."),
  RANGE(HttpStatus.UNPROCESSABLE_CONTENT, "Choose a period of at most 92 days."),
  NO_CONSENT(
      HttpStatus.CONFLICT,
      "This patient did not agree to WhatsApp messages. Change it in the patient's details first."),
  BAD_MOBILE(HttpStatus.UNPROCESSABLE_CONTENT, "Enter a 10-digit mobile number."),
  NEVER_SENT(
      HttpStatus.CONFLICT,
      "A confidential test is never sent by message. Hand the report over in person."),
  NOTHING_TO_RECOLLECT(HttpStatus.CONFLICT, "No sample of this visit waits to be drawn again."),
  DOCTOR_NAME(HttpStatus.UNPROCESSABLE_CONTENT, "Enter the doctor's name."),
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
