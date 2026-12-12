package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.settings.SettingsCache;
import com.nallam.hms.platform.user.Role;
import org.springframework.stereotype.Component;

/**
 * Whether two-step sign-in is asked (D-026): never on staging (the environment does not have it),
 * and in production as the Super Admin's switch says. A missing or unreadable setting counts as on,
 * so a broken row can never quietly drop the second step.
 */
@Component
public class TwoStepSwitch {

  static final String KEY = "security.twoStepRequired";

  private final SettingsCache settings;
  private final SignInPolicy policy;

  TwoStepSwitch(SettingsCache settings, SignInPolicy policy) {
    this.settings = settings;
    this.policy = policy;
  }

  public boolean isAvailable() {
    return policy.twoStepAvailable();
  }

  /** The stored switch, whatever the environment. */
  public boolean isSwitchedOn() {
    return !"false".equals(settings.get(KEY).map(SettingsCache.Stored::value).orElse("true"));
  }

  /** Call after saving the switch: the new value counts once the save commits. */
  void saved() {
    settings.evictAfterCommit(KEY);
  }

  /** True when this role must give a code from the phone at sign-in (its tick, R-8). */
  public boolean requiredFor(Role role) {
    return isAvailable() && role.isNeedsTwoStep() && isSwitchedOn();
  }
}
