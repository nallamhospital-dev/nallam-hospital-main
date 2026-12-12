package com.nallam.hms.platform.api.error;

/** A hospital rule refused the action (normally HTTP 422). */
public class BusinessRuleException extends HmsException {

  public BusinessRuleException(ErrorCode code, Object... args) {
    super(code, args);
  }
}
