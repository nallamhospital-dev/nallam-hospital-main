package com.nallam.hms.common.stock.domain;

import com.nallam.hms.common.stock.api.StockLedger.BatchStock;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The ledger's arithmetic. Pure, so table-tested. */
public final class StockRules {

  static final BigDecimal MAX_QTY = new BigDecimal("100000");

  private StockRules() {}

  /** in − out as a signed change, after checking the movement's shape. */
  public static BigDecimal change(BigDecimal qtyIn, BigDecimal qtyOut) {
    BigDecimal in = qtyIn == null ? BigDecimal.ZERO : qtyIn;
    BigDecimal out = qtyOut == null ? BigDecimal.ZERO : qtyOut;
    if (in.signum() < 0
        || out.signum() < 0
        || (in.signum() > 0) == (out.signum() > 0)
        || in.max(out).compareTo(MAX_QTY) > 0
        || in.max(out).stripTrailingZeros().scale() > 2) {
      throw new BusinessRuleException(StockError.BAD_QTY);
    }
    return in.subtract(out);
  }

  /** The new balance; never below zero (ER §3 rule). */
  public static BigDecimal apply(BigDecimal balance, BigDecimal change) {
    BigDecimal next = balance.add(change);
    if (next.signum() < 0) {
      throw new BusinessRuleException(
          StockError.NOT_ENOUGH,
          balance.stripTrailingZeros().toPlainString(),
          change.negate().stripTrailingZeros().toPlainString());
    }
    return next;
  }

  /** FEFO pick: unexpired, in stock, earliest expiry first (no expiry last). */
  public static List<BatchStock> fefo(
      List<BatchStock> batches, LocalDate today, BigDecimal needed) {
    List<BatchStock> usable =
        batches.stream()
            .filter(b -> b.qty().signum() > 0)
            .filter(b -> b.expiryDate() == null || !b.expiryDate().isBefore(today))
            .sorted(
                Comparator.comparing(
                        BatchStock::expiryDate, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(BatchStock::batchId))
            .toList();
    if (needed == null) {
      return usable;
    }
    List<BatchStock> picked = new ArrayList<>();
    BigDecimal left = needed;
    for (BatchStock b : usable) {
      if (left.signum() <= 0) {
        break;
      }
      picked.add(b);
      left = left.subtract(b.qty());
    }
    return picked;
  }
}
