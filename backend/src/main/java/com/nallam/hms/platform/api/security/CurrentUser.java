package com.nallam.hms.platform.api.security;

/** Who is calling, for modules that store "done by" (registered_by, created_by …). */
public interface CurrentUser {

  /** The signed-in user's id; fails if there is none (a module endpoint is never anonymous). */
  long id();

  boolean has(String permission);
}
