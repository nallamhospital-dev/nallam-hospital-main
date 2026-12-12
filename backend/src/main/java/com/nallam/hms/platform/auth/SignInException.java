package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.api.error.ErrorCode;
import com.nallam.hms.platform.api.error.HmsException;

/** A sign-in or own-account failure; the standard error handler turns it into the error body. */
public final class SignInException extends HmsException {

  public SignInException(ErrorCode code, Object... args) {
    super(code, args);
  }
}
