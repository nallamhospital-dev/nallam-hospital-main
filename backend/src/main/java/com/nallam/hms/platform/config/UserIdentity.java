package com.nallam.hms.platform.config;

/** Implemented by the signed-in principal, so infrastructure can read the user id. */
public interface UserIdentity {
  long userId();
}
