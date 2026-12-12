package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.api.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of sign-in, sessions and own-account actions (01-platform §14). */
public enum SignInError implements ErrorCode {
  BAD_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Wrong user name or password."),
  ACCOUNT_LOCKED(
      HttpStatus.LOCKED,
      "Too many wrong attempts. Your account is locked until %s. Ask the administrator to unlock it."),
  TOO_MANY_ATTEMPTS(
      HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Wait a minute and try again."),
  NETWORK_NOT_ALLOWED(HttpStatus.FORBIDDEN, "Sign-in is allowed only from the hospital network."),
  WORKSTATION_NOT_ALLOWED(HttpStatus.FORBIDDEN, "This computer is not registered for your role."),
  TWO_STEP_INVALID(
      HttpStatus.UNAUTHORIZED,
      "That code is not right. Check the time on your phone and try again."),
  TWO_STEP_ALREADY_SET_UP(
      HttpStatus.CONFLICT,
      "Two-step sign-in is already set up. Ask the administrator to reset it first."),
  TWO_STEP_NOT_AVAILABLE(HttpStatus.CONFLICT, "Two-step sign-in is not used on this system."),
  TWO_STEP_NOT_STARTED(
      HttpStatus.CONFLICT, "Start the two-step set-up again: scan the new QR code first."),
  PASSWORD_POLICY(HttpStatus.UNPROCESSABLE_CONTENT, "%s"),
  PASSWORD_CURRENT_WRONG(HttpStatus.UNPROCESSABLE_CONTENT, "Your current password is not right."),
  SESSION_EXPIRED(
      HttpStatus.UNAUTHORIZED,
      "You were signed out after a period of inactivity. Please sign in again."),
  SIGNED_IN_ELSEWHERE(
      HttpStatus.UNAUTHORIZED,
      "Your account was used to sign in on another computer, so you were signed out here. If"
          + " that was not you, change your password and tell the hospital administrator."),
  ACCOUNT_CHANGED_ELSEWHERE(
      HttpStatus.UNAUTHORIZED,
      "Your password or two-step sign-in was changed on another computer, so you were signed out"
          + " here. If that was not you, tell the hospital administrator."),
  SESSION_ENDED_BY_ADMIN(
      HttpStatus.UNAUTHORIZED,
      "The hospital administrator changed your account or ended your session. Please sign in"
          + " again.");

  private final HttpStatus status;
  private final String template;

  SignInError(HttpStatus status, String template) {
    this.status = status;
    this.template = template;
  }

  @Override
  public HttpStatus status() {
    return status;
  }

  @Override
  public String messageTemplate() {
    return template;
  }
}
