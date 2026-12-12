package com.nallam.hms.platform.api.error;

/** The record changed underneath the user, or the action clashes with existing data. */
public class ConflictException extends HmsException {

  public ConflictException(ErrorCode code, Object... args) {
    super(code, args);
  }
}
