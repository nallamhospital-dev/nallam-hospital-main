package com.nallam.hms.platform.user;

import java.time.Duration;

/**
 * P-3: after {@code attempts} wrong tries the account locks for {@code base}, doubling with each
 * further lock (15 → 30 → 60 min …) up to {@code max}. A successful sign-in starts the doubling
 * over (D-025).
 */
public record Lockout(int attempts, Duration base, Duration max) {

  public Duration durationOfLock(int lockNumber) {
    if (lockNumber < 1) {
      throw new IllegalArgumentException("lockNumber starts at 1");
    }
    Duration duration = base;
    for (int i = 1; i < lockNumber && duration.compareTo(max) < 0; i++) {
      duration = duration.multipliedBy(2);
    }
    return duration.compareTo(max) > 0 ? max : duration;
  }
}
