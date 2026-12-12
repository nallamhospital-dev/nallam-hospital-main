package com.nallam.hms.platform.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** P-3: 15 min, then 30, 60 … never above 24 h. */
class LockoutTest {

  private final Lockout lockout = new Lockout(5, Duration.ofMinutes(15), Duration.ofHours(24));

  @ParameterizedTest(name = "lock {0} lasts {1} minutes")
  @CsvSource({
    "1, 15",
    "2, 30",
    "3, 60",
    "4, 120",
    "5, 240",
    "6, 480",
    "7, 960",
    "8, 1440",
    "9, 1440",
    "40, 1440"
  })
  void doublesUpToTheMaximum(int lockNumber, long minutes) {
    assertThat(lockout.durationOfLock(lockNumber)).isEqualTo(Duration.ofMinutes(minutes));
  }

  @Test
  void lockNumbersStartAtOne() {
    assertThatThrownBy(() -> lockout.durationOfLock(0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void accountLocksOnTheFifthWrongAttemptAndOpensAfterwards() {
    Instant t0 = Instant.parse("2026-12-06T04:45:00Z");
    UserAccount user = UserAccount.create("reception1", "Priya Raman", new Role(), "hash", t0);
    for (int i = 1; i <= 4; i++) {
      assertThat(user.recordFailedAttempt(lockout, t0)).isNull();
    }
    Instant until = user.recordFailedAttempt(lockout, t0);
    assertThat(until).isEqualTo(t0.plus(Duration.ofMinutes(15)));
    assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
    assertThat(user.isLockedAt(t0.plusSeconds(60))).isTrue();
    assertThat(user.isLockedAt(until)).isFalse();

    for (int i = 1; i <= 5; i++) {
      user.recordFailedAttempt(lockout, until);
    }
    assertThat(user.getLockedUntil()).isEqualTo(until.plus(Duration.ofMinutes(30)));

    user.recordSignIn(until.plus(Duration.ofHours(1)), "192.168.1.20");
    assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    assertThat(user.getFailedCount()).isZero();
    assertThat(user.getLockCount()).isZero();
    assertThat(user.getLockedUntil()).isNull();
  }
}
