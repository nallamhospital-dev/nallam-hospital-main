package com.nallam.hms.common.lab.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** Lab stock arithmetic (source §16.6 and §16.9). Pure, so table-tested. */
public final class LabStockRules {

  private static final BigDecimal HUNDRED = new BigDecimal("100");

  /** One item over a period. {@code countLoss} below zero means a count found more. */
  public record Totals(
      BigDecimal billed,
      BigDecimal run,
      BigDecimal used,
      BigDecimal qc,
      BigDecimal repeat,
      BigDecimal waste,
      BigDecimal countLoss) {}

  private LabStockRules() {}

  /** The earlier of (opened + days) and the lot's expiry; null when neither is known. */
  public static LocalDate useBy(LocalDate opened, Integer openDays, LocalDate expiry) {
    LocalDate byDays = openDays == null ? null : opened.plusDays(openDays);
    if (byDays == null || expiry == null) {
      return byDays == null ? expiry : byDays;
    }
    return byDays.isBefore(expiry) ? byDays : expiry;
  }

  /** Used for tests but not explained by a drawn sample; should be zero. */
  public static BigDecimal unexplained(Totals t) {
    return t.used().subtract(t.run());
  }

  public static BigDecimal consumed(Totals t) {
    return t.used().add(t.qc()).add(t.repeat()).add(t.waste()).add(t.countLoss());
  }

  /** Billable tests per hundred units consumed; null when nothing was consumed. */
  public static BigDecimal efficiency(Totals t) {
    BigDecimal c = consumed(t);
    return c.signum() <= 0 ? null : t.run().multiply(HUNDRED).divide(c, 1, RoundingMode.HALF_UP);
  }

  public static boolean validQty(BigDecimal q) {
    return q != null
        && q.signum() > 0
        && q.stripTrailingZeros().scale() <= 2
        && q.compareTo(new BigDecimal("100000")) <= 0;
  }
}
