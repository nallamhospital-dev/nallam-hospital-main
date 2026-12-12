package com.nallam.hms.platform.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SignInRateLimiterTest {

  @Test
  void fiveTriesAMinutePerAccountFromOneAddress() {
    SignInRateLimiter limiter = new SignInRateLimiter();
    for (int i = 0; i < 5; i++) {
      assertThat(limiter.tryAttempt("192.168.1.20", "reception1")).isTrue();
    }
    assertThat(limiter.tryAttempt("192.168.1.20", "reception1")).isFalse();
    assertThat(limiter.tryAttempt("192.168.1.20", "pharmacy1")).isTrue();
    assertThat(limiter.tryAttempt("192.168.1.21", "reception1")).isTrue();
  }

  @Test
  void thirtyTriesAMinutePerAddress() {
    SignInRateLimiter limiter = new SignInRateLimiter();
    for (int i = 0; i < 30; i++) {
      assertThat(limiter.tryAttempt("192.168.1.20", "user" + i)).isTrue();
    }
    assertThat(limiter.tryAttempt("192.168.1.20", "someone")).isFalse();
    assertThat(limiter.tryAttempt("192.168.1.21", "someone")).isTrue();
  }
}
