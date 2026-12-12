package com.nallam.hms.platform.api.security;

import java.util.Collection;
import java.util.Map;

/** Staff names for "registered by" lines, so modules never read the users table themselves. */
public interface UserNames {

  /** Full names by user id; unknown ids are left out. */
  Map<Long, String> of(Collection<Long> userIds);

  /** Staff (not switched off) whose role holds the permission, by id; e.g. who may be a doctor. */
  Map<Long, String> holding(String permission);
}
