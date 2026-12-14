package com.nallam.hms.pharmacy.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Pharmacy money (K10 §3): MRP includes GST; the bill is rounded to the rupee. */
public final class PharmacyRules {

  private PharmacyRules() {}

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  public record LineMoney(BigDecimal amount, BigDecimal taxable, BigDecimal gst) {}

  public record Totals(BigDecimal gross, BigDecimal roundOff, BigDecimal total) {}

  /** {@code amount = qty × MRP}; taxable value = amount × 100 / (100 + GST%); GST is the rest. */
  public static LineMoney line(BigDecimal qty, BigDecimal mrp, BigDecimal gstPct) {
    BigDecimal amount = qty.multiply(mrp).setScale(2, RoundingMode.HALF_UP);
    BigDecimal pct = gstPct == null ? BigDecimal.ZERO : gstPct;
    BigDecimal taxable = amount.multiply(HUNDRED).divide(HUNDRED.add(pct), 2, RoundingMode.HALF_UP);
    return new LineMoney(amount, taxable, amount.subtract(taxable));
  }

  public static Totals totals(List<BigDecimal> amounts) {
    BigDecimal gross =
        amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
    BigDecimal total = gross.setScale(0, RoundingMode.HALF_UP).setScale(2);
    return new Totals(gross, total.subtract(gross), total);
  }

  /** Refund for returned units: the line's amount per unit sold × units returned. */
  public static BigDecimal refund(BigDecimal lineAmount, BigDecimal qtySold, BigDecimal qtyBack) {
    return lineAmount.multiply(qtyBack).divide(qtySold, 2, RoundingMode.HALF_UP);
  }

  /** A whole number of units above zero. */
  public static boolean wholeUnits(BigDecimal qty) {
    return qty != null && qty.signum() > 0 && qty.stripTrailingZeros().scale() <= 0;
  }

  public static String statusAfterPayment(BigDecimal paid, BigDecimal total) {
    if (paid.compareTo(total) >= 0) {
      return "PAID";
    }
    return paid.signum() > 0 ? "PARTIALLY_PAID" : "UNPAID";
  }
}
