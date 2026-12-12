package com.nallam.hms.platform.auth;

import java.time.Instant;

/**
 * Things the Owner must hear about at once (01-platform §10); each becomes a critical bell message
 * for the Super Admin (notifications.OwnerAlertNotifier).
 */
public sealed interface OwnerAlert {

  record AccountLocked(long userId, Instant lockedUntil) implements OwnerAlert {}

  /** Two-step sign-in for Owner and Admin was switched on or off (D-026). */
  record TwoStepSwitched(long byUserId, boolean on) implements OwnerAlert {}

  /** A role gained a responsibility from the Platform group (01-platform §19). */
  record RoleGainedPlatformResponsibility(long byUserId, long roleId, java.util.Set<String> codes)
      implements OwnerAlert {}

  /** Network access rules changed (01-platform §10). */
  record NetworkSettingChanged(long byUserId, String key, String value) implements OwnerAlert {}

  record PrivilegedSignInFromNewNetwork(long userId, String roleCode, String network)
      implements OwnerAlert {}
}
