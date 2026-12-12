package com.nallam.hms.platform.config;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * DATETIME(3) columns hold hospital (IST) wall-clock time (D-006). Plain JDBC code converts through
 * here so it agrees with Hibernate's {@code hibernate.jdbc.time_zone}.
 */
public final class DbTime {

  private DbTime() {}

  /** The column keeps milliseconds only; truncating first keeps hashes and comparisons exact. */
  public static Instant millis(Instant instant) {
    return instant.truncatedTo(ChronoUnit.MILLIS);
  }

  public static LocalDateTime toDb(Instant instant, ZoneId zone) {
    return LocalDateTime.ofInstant(millis(instant), zone);
  }

  public static Instant fromDb(LocalDateTime value, ZoneId zone) {
    return value == null ? null : value.atZone(zone).toInstant();
  }
}
