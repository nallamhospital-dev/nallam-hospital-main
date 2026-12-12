package com.nallam.hms.platform.mfa;

import java.time.Instant;

/** Test helper: what an authenticator app would show for a manual key at a moment. */
public final class TotpCodes {

  private TotpCodes() {}

  public static String codeFor(String manualKey, Instant at) {
    return Totp.code(Base32.decode(manualKey), Totp.stepAt(at));
  }
}
