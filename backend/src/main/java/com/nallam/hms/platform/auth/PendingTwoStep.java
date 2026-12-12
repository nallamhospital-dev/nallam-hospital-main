package com.nallam.hms.platform.auth;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;

/** Password accepted, code still due. Kept in the session; it is not a signed-in state. */
record PendingTwoStep(long userId, Long workstationId, Instant passwordOkAt)
    implements Serializable {

  @Serial private static final long serialVersionUID = 1L;

  static final String SESSION_KEY = PendingTwoStep.class.getName();
}
