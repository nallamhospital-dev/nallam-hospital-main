package com.nallam.hms.platform.api.error;

import java.util.Objects;

/**
 * Base of every expected failure. The global handler turns it into the standard error body with the
 * code's HTTP status; it is never logged as an error because it is part of normal work.
 */
public abstract class HmsException extends RuntimeException {

  private final transient ErrorCode code;

  protected HmsException(ErrorCode code, Object... args) {
    super(Objects.requireNonNull(code, "code").message(args));
    this.code = code;
  }

  public ErrorCode code() {
    return code;
  }
}
