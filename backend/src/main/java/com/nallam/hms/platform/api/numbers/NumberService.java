package com.nallam.hms.platform.api.numbers;

import java.time.LocalDate;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hands out the next visible number (K17, 01-platform §4.7). It must run inside the caller's
 * transaction: the sequence row stays locked until the bill, receipt or record that uses the number
 * is saved, so parallel counters never share a number and a rolled-back save leaves no gap.
 */
@Service
public class NumberService {

  /** Doctor codes and similar: short, plain, never part of an SQL string. */
  private static final Pattern SCOPE = Pattern.compile("^[A-Z0-9]{1,20}$");

  private static final String NO_PERIOD = "-";

  private final JdbcClient jdbc;

  NumberService(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** The next number of a yearly or never-resetting series, on the given business date. */
  @Transactional(propagation = Propagation.MANDATORY)
  public String next(NumberKey key, LocalDate businessDate) {
    if (key.reset() == NumberKey.Reset.DAILY) {
      throw new IllegalArgumentException(key + " restarts each day per counter; give its scope");
    }
    return format(key, businessDate, "", take(key, periodOf(key, businessDate)));
  }

  /**
   * The next number of a daily series kept per scope, e.g. OP tokens per department code per day:
   * {@code next(OP_TOKEN, today, "GM")} gives "GM-012".
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public String next(NumberKey key, LocalDate businessDate, String scope) {
    if (key.reset() != NumberKey.Reset.DAILY) {
      throw new IllegalArgumentException(key + " has no scope");
    }
    if (scope == null || !SCOPE.matcher(scope).matches()) {
      throw new IllegalArgumentException("A scope is 1–20 capital letters or digits");
    }
    long value = take(key, businessDate + "/" + scope);
    return format(key, businessDate, scope + "-", value);
  }

  private long take(NumberKey key, String period) {
    // Creating the row for a new year or day must not race: the insert is a no-op when it exists,
    // and FOR UPDATE then makes every other caller wait for this transaction.
    jdbc.sql(
            "INSERT INTO number_sequences (seq_key, period, current_value) VALUES (:k, :p, 0)"
                + " ON DUPLICATE KEY UPDATE seq_key = seq_key")
        .param("k", key.name())
        .param("p", period)
        .update();
    long last =
        jdbc.sql(
                "SELECT current_value FROM number_sequences WHERE seq_key = :k AND period = :p"
                    + " FOR UPDATE")
            .param("k", key.name())
            .param("p", period)
            .query(Long.class)
            .single();
    long next = last + 1;
    jdbc.sql("UPDATE number_sequences SET current_value = :v WHERE seq_key = :k AND period = :p")
        .param("v", next)
        .param("k", key.name())
        .param("p", period)
        .update();
    return next;
  }

  static String periodOf(NumberKey key, LocalDate businessDate) {
    return switch (key.reset()) {
      case NEVER, SERIES -> NO_PERIOD;
      case YEARLY -> Integer.toString(businessDate.getYear());
      case DAILY -> businessDate.toString();
    };
  }

  static String format(NumberKey key, LocalDate businessDate, String scopePrefix, long value) {
    if (key.reset() == NumberKey.Reset.SERIES) {
      return scopePrefix + key.prefix() + inSeries(value, key.digits());
    }
    String digits = Long.toString(value);
    if (digits.length() < key.digits()) {
      digits = "0".repeat(key.digits() - digits.length()) + digits;
    }
    String prefix = key.prefix().replace("{yyyy}", Integer.toString(businessDate.getYear()));
    return scopePrefix + prefix + digits;
  }

  /**
   * The running count as series letter + number: with 6 digits, 999999 is A999999 and 1000000 is
   * B000001. Numbers never repeat, so the count runs out after Z.
   */
  static String inSeries(long value, int digits) {
    long perSeries = (long) Math.pow(10, digits) - 1;
    long series = (value - 1) / perSeries;
    if (value < 1 || series >= 26) {
      throw new IllegalStateException("Series numbers run from A to Z; count " + value);
    }
    String number = Long.toString((value - 1) % perSeries + 1);
    return (char) ('A' + series) + "0".repeat(digits - number.length()) + number;
  }
}
