package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.settings.SettingsCache;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * How many browsers one user may stay signed in on at the same time (D-046): the Owner's setting, 1
 * to 5. An environment that turns {@code hms.sign-in.single-session} off has no limit at all. A
 * missing or unreadable setting counts as 1, so a broken row can never quietly allow more.
 */
@Component
public class SessionLimit {

  static final String KEY = "security.maxSessionsPerUser";
  public static final int MIN = 1;
  public static final int MAX = 5;
  public static final int NO_LIMIT = 0;

  /** The stored value and its edit version (version -1 when the row is missing). */
  public record Stored(int maxSessionsPerUser, int version) {}

  private final SettingsCache settings;
  private final SignInPolicy policy;

  SessionLimit(SettingsCache settings, SignInPolicy policy) {
    this.settings = settings;
    this.policy = policy;
  }

  /** The limit that applies at sign-in, or {@link #NO_LIMIT}. */
  public int perUser() {
    return policy.singleSession() ? parse(settings.get(KEY)).maxSessionsPerUser() : NO_LIMIT;
  }

  public Stored stored() {
    return parse(settings.get(KEY));
  }

  Stored storedFresh() {
    return parse(settings.fresh(KEY));
  }

  void saved() {
    settings.evictAfterCommit(KEY);
  }

  private static Stored parse(Optional<SettingsCache.Stored> row) {
    if (row.isEmpty()) {
      return new Stored(MIN, -1);
    }
    try {
      int value = Integer.parseInt(row.get().value().strip());
      return new Stored(value >= MIN && value <= MAX ? value : MIN, row.get().version());
    } catch (NumberFormatException e) {
      return new Stored(MIN, row.get().version());
    }
  }
}
