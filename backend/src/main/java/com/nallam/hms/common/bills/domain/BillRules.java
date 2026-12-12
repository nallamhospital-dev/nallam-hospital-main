package com.nallam.hms.common.bills.domain;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** A bill's arithmetic (K07 §1, §9). Pure, so table-tested. */
public final class BillRules {

  static final int MAX_LINES = 100;
  static final int MAX_QTY = 100;
  private static final BigDecimal HUNDRED = new BigDecimal("100");

  private BillRules() {}

  public record Totals(
      BigDecimal gross,
      BigDecimal discount,
      BigDecimal net,
      BigDecimal roundOff,
      BigDecimal payable) {}

  public static void checkLineCount(int lines) {
    if (lines == 0) {
      throw new BusinessRuleException(BillError.NO_LINES);
    }
    if (lines > MAX_LINES) {
      throw new BusinessRuleException(BillError.TOO_MANY_LINES);
    }
  }

  /** Whole units only: services and tests are counted, never weighed. */
  public static void checkQty(int line, BigDecimal qty) {
    if (qty == null
        || qty.signum() <= 0
        || qty.stripTrailingZeros().scale() > 0
        || qty.compareTo(BigDecimal.valueOf(MAX_QTY)) > 0) {
      throw new BusinessRuleException(
          BillError.BAD_LINE, line, "the quantity is a whole number from 1 to 100");
    }
  }

  public static BigDecimal amount(BigDecimal qty, BigDecimal rate) {
    return qty.multiply(rate).setScale(2, RoundingMode.HALF_UP);
  }

  /** Gross − discount, then rounded to the nearest rupee for collection, as the templates show. */
  public static Totals totals(List<BigDecimal> amounts, BigDecimal discount) {
    BigDecimal gross =
        amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
    BigDecimal d = discount == null ? BigDecimal.ZERO : discount.setScale(2, RoundingMode.HALF_UP);
    if (d.signum() < 0 || d.compareTo(gross) > 0 || discount != null && discount.scale() > 2) {
      throw new BusinessRuleException(BillError.BAD_DISCOUNT);
    }
    BigDecimal net = gross.subtract(d);
    BigDecimal payable =
        net.setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY);
    return new Totals(gross, d, net, payable.subtract(net), payable);
  }

  /** Discount as a percent of gross, two places; 0 for a free bill. */
  public static BigDecimal percent(BigDecimal discount, BigDecimal gross) {
    if (gross.signum() == 0) {
      return BigDecimal.ZERO;
    }
    return discount.multiply(HUNDRED).divide(gross, 2, RoundingMode.HALF_UP);
  }

  public static boolean needsApproval(BigDecimal pct, BigDecimal limitPct) {
    return pct.compareTo(limitPct) > 0;
  }

  public static BillStatus statusAfterPayment(BigDecimal paid, BigDecimal payable) {
    if (paid.signum() == 0) {
      return BillStatus.UNPAID;
    }
    return paid.compareTo(payable) >= 0 ? BillStatus.PAID : BillStatus.PARTIALLY_PAID;
  }
}
