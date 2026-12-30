package com.nallam.hms.masters.domain;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum MasterError implements ErrorCode {
  PLACE_STAFF(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Only people who may ask for stock can be staff of a place."),
  NOT_FOUND(HttpStatus.NOT_FOUND, "This record no longer exists. Reload the list."),
  CHANGED(
      HttpStatus.CONFLICT,
      "Someone else changed this record a moment ago. Reload to see their changes, then edit again."),
  CODE_TAKEN(HttpStatus.CONFLICT, "The code %s is already used."),
  NAME_TAKEN(HttpStatus.CONFLICT, "%s already exists."),
  CODE_RESERVED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Codes starting with CON-, BED- or NUR- are kept for doctors' fees and bed rates."),
  BAD_RATE(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Enter an amount from ₹0 to ₹99,99,999.99 with at most two decimals."),
  DEPARTMENT_IN_USE(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "This department still has active doctors. Move or switch them off first."),
  DEPARTMENT_INACTIVE(
      HttpStatus.UNPROCESSABLE_CONTENT, "Choose an active department for the doctor."),
  WARD_IN_USE(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "This ward still has beds in service. Switch the beds off first."),
  WARD_INACTIVE(HttpStatus.UNPROCESSABLE_CONTENT, "Switch the ward on before adding beds."),
  BAD_HOURS(HttpStatus.UNPROCESSABLE_CONTENT, "The OP start time must be before the end time."),
  NO_DAYS(HttpStatus.UNPROCESSABLE_CONTENT, "Choose at least one OP day."),
  LOGIN_NOT_DOCTOR(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Only an account whose role can consult (op.consult) can be linked to a doctor."),
  LOGIN_TAKEN(HttpStatus.CONFLICT, "That login is already linked to another doctor."),
  STRENGTH_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "Enter the strength of the medicine."),
  MAKER_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "Enter the manufacturer."),
  BAD_GST(HttpStatus.UNPROCESSABLE_CONTENT, "GST must be 0, 5, 12, 18 or 28 per cent."),
  BAD_GSTIN(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Enter the 15-character GSTIN as printed on the supplier's bill, e.g. 33AAKFS4821M1Z2."),
  LAB_ITEMS_ELSEWHERE(
      HttpStatus.UNPROCESSABLE_CONTENT, "Lab items are kept in the lab's own item list."),
  LAB_TEST(HttpStatus.UNPROCESSABLE_CONTENT, "%s."),
  LAB_ITEM(HttpStatus.UNPROCESSABLE_CONTENT, "%s."),
  REASON(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Write the reason for this change; it is kept in the history."),
  NOTHING_CHANGED(HttpStatus.UNPROCESSABLE_CONTENT, "Nothing was changed."),
  BED_RATE_CLEARED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "A bed or nursing rate that is set cannot be cleared; enter 0 if there is no charge.");

  private final HttpStatus status;
  private final String messageTemplate;

  MasterError(HttpStatus status, String messageTemplate) {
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
