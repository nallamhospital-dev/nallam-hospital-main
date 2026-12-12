package com.nallam.hms.platform.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Remembers why a session was ended for its user, keyed by a hash of the session id, so the next
 * request with the old cookie can say "signed in on another computer" or "ended by the
 * administrator" instead of "inactivity". The session itself is still deleted at once.
 */
@Component
public class SessionEndings {

  /** Longer than the 12-hour session limit, so any cookie that could still come back is known. */
  private static final Duration KEEP = Duration.ofDays(1);

  private final JdbcClient jdbc;
  private final Clock clock;

  SessionEndings(JdbcClient jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  public void record(String sessionId, SignInError reason) {
    LocalDateTime now = LocalDateTime.now(clock);
    jdbc.sql(
            "INSERT INTO ended_sessions (session_hash, reason, ended_at) VALUES (:h, :r, :at)"
                + " ON DUPLICATE KEY UPDATE reason = VALUES(reason), ended_at = VALUES(ended_at)")
        .param("h", hash(sessionId))
        .param("r", reason.name())
        .param("at", now)
        .update();
    jdbc.sql("DELETE FROM ended_sessions WHERE ended_at < :before")
        .param("before", now.minus(KEEP))
        .update();
  }

  public Optional<SignInError> reasonFor(String sessionId) {
    if (sessionId == null || sessionId.isBlank()) {
      return Optional.empty();
    }
    return jdbc.sql("SELECT reason FROM ended_sessions WHERE session_hash = :h")
        .param("h", hash(sessionId))
        .query(String.class)
        .optional()
        .map(SignInError::valueOf);
  }

  private static String hash(String sessionId) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(sessionId.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
    }
  }
}
