package com.nallam.hms.platform.api.error;

/**
 * A row-level rule refused the user (own queue, own counter, no self-approval). Plain permission
 * codes are enforced by {@code @PreAuthorize}; this is for the checks a code cannot express.
 */
public class PermissionDeniedException extends HmsException {

  public PermissionDeniedException() {
    super(CommonError.PERMISSION_DENIED);
  }

  public PermissionDeniedException(ErrorCode code, Object... args) {
    super(code, args);
  }
}
