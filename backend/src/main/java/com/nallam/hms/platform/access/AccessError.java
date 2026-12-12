package com.nallam.hms.platform.access;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Rules of roles and user accounts (01-platform §4.4, §5, §19). */
public enum AccessError implements ErrorCode {
  ROLE_LOCKED(HttpStatus.UNPROCESSABLE_CONTENT, "The Super Admin role cannot be changed."),
  ROLE_NAME_TAKEN(HttpStatus.CONFLICT, "A role with this name already exists."),
  ROLE_EMPTY(HttpStatus.UNPROCESSABLE_CONTENT, "Tick at least one responsibility for the role."),
  ROLE_IN_USE(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "This role is given to active users (%s). Move them to another role first."),
  ROLE_NOT_ACTIVE(
      HttpStatus.UNPROCESSABLE_CONTENT, "This role is switched off. Choose an active role."),
  ROLE_ABOVE_YOURS(
      HttpStatus.FORBIDDEN,
      "You can only manage roles and accounts with no more access than yours."),
  RESPONSIBILITY_RESERVED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "Only the Super Admin can hold these responsibilities: %s."),
  RESPONSIBILITY_UNKNOWN(HttpStatus.UNPROCESSABLE_CONTENT, "Unknown responsibilities: %s."),
  LICENCE_LIMIT_REACHED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "The licence allows %s active accounts. Deactivate an account first."),
  LAST_SUPER_ADMIN(
      HttpStatus.UNPROCESSABLE_CONTENT, "At least one active Super Admin account is required."),
  OWN_ROLE_CHANGE(HttpStatus.UNPROCESSABLE_CONTENT, "You cannot change your own role."),
  OWN_ACCOUNT(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "You cannot do this to your own account. Use My Profile instead."),
  USERNAME_TAKEN(HttpStatus.CONFLICT, "This username is already in use."),
  SIGNATORY_DETAILS_REQUIRED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "A lab signatory needs a qualification and a medical council reg. no."),
  PASSWORD_POLICY(HttpStatus.UNPROCESSABLE_CONTENT, "%s"),
  NOT_LOCKED(HttpStatus.UNPROCESSABLE_CONTENT, "This account is not locked."),
  NO_TWO_STEP(HttpStatus.UNPROCESSABLE_CONTENT, "This account has not set up two-step sign-in.");

  private final HttpStatus status;
  private final String messageTemplate;

  AccessError(HttpStatus status, String messageTemplate) {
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
