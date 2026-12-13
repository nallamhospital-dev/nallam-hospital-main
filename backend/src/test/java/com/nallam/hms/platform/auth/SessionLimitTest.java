package com.nallam.hms.platform.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.session.MapSession;

/** Which sessions end when a user signs in at the limit (D-046). */
class SessionLimitTest {

  private static final Instant NOW = Instant.now();

  private static MapSession session(String id, int minutesAgo) {
    MapSession s = new MapSession(id);
    s.setCreationTime(NOW.minus(Duration.ofMinutes(minutesAgo)));
    s.setLastAccessedTime(NOW);
    s.setMaxInactiveInterval(Duration.ofMinutes(30));
    return s;
  }

  @Test
  void underTheLimitNothingEnds() {
    assertThat(SessionManager.oldestToEnd(List.of(session("a", 10)), null, 2)).isEmpty();
  }

  @Test
  void atTheLimitTheOldestEndsSoTheNewOneFits() {
    List<MapSession> open = List.of(session("newer", 5), session("oldest", 50), session("mid", 20));
    assertThat(SessionManager.oldestToEnd(open, null, 3)).containsExactly("oldest");
  }

  @Test
  void overTheLimitEndsOldestFirstUntilOneSlotIsFree() {
    List<MapSession> open =
        List.of(session("d", 1), session("b", 30), session("a", 40), session("c", 10));
    assertThat(SessionManager.oldestToEnd(open, null, 2)).containsExactly("a", "b", "c");
  }

  @Test
  void limitOneEndsEveryOtherSessionAsBefore() {
    List<MapSession> open = List.of(session("x", 3), session("y", 9));
    assertThat(SessionManager.oldestToEnd(open, null, 1)).containsExactlyInAnyOrder("x", "y");
  }

  @Test
  void theSigningInBrowsersOwnSessionIsNotCounted() {
    List<MapSession> open = List.of(session("mine", 60), session("other", 5));
    assertThat(SessionManager.oldestToEnd(open, "mine", 2)).isEmpty();
  }

  @Test
  void expiredSessionsDoNotCount() {
    MapSession expired = session("gone", 90);
    expired.setLastAccessedTime(NOW.minus(Duration.ofMinutes(60)));
    List<MapSession> open = List.of(expired, session("live", 5));
    assertThat(SessionManager.oldestToEnd(open, null, 2)).isEmpty();
  }
}
