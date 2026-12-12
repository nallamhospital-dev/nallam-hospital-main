package com.nallam.hms.platform.api.error;

/** The record does not exist, or the user may not know that it exists. */
public class NotFoundException extends HmsException {

  public NotFoundException() {
    super(CommonError.NOT_FOUND);
  }

  public NotFoundException(ErrorCode code, Object... args) {
    super(code, args);
  }
}
