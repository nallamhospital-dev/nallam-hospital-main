package com.nallam.hms.platform.auth;

/**
 * How far a signed-in session may go. Anything but FULL may only use /auth and /me, so a user who
 * must change their password or set up two-step sign-in can do nothing else first (P-7, §4.3).
 */
public enum SignInStage {
  MUST_CHANGE_PASSWORD,
  MUST_SET_UP_TWO_STEP,
  FULL
}
