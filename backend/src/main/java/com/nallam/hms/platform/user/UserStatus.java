package com.nallam.hms.platform.user;

/** ACTIVE ⇄ LOCKED (too many wrong attempts, or unlocked/expired), any → DISABLED ⇄ ACTIVE. */
public enum UserStatus {
  ACTIVE,
  LOCKED,
  DISABLED
}
