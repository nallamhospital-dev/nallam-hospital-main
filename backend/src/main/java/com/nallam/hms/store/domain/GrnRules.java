package com.nallam.hms.store.domain;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Receive-stock rules (K09 §3, source §7.3–7.4). Pure, so table-tested. */
public final class GrnRules {

  static final int MAX_LINES = 200;
  static final BigDecimal MAX_QTY = new BigDecimal("100000");
  private static final BigDecimal HUNDRED = new BigDecimal("100");

  private GrnRules() {}

  public record Line(
      int no,
      String itemType,
      String batchNo,
      LocalDate mfgDate,
      LocalDate expiryDate,
      BigDecimal invoiceQty,
      BigDecimal receivedQty,
      BigDecimal rate,
      BigDecimal mrp) {}

  public record Limits(int shortDatedDays, BigDecimal discrepancyPct, BigDecimal highValueBill) {}

  public static void checkCount(int lines) {
    if (lines == 0) {
      throw new BusinessRuleException(StoreError.NO_LINES);
    }
    if (lines > MAX_LINES) {
      throw new BusinessRuleException(StoreError.TOO_MANY_LINES);
    }
  }

  /** Errors that stop the bill: the store must fix them before posting. */
  public static void check(Line l, LocalDate today) {
    if (!whole(l.invoiceQty()) || !whole(l.receivedQty())) {
      throw fail(l, "quantities are whole numbers from 1 to 1,00,000");
    }
    if (l.rate() == null || l.rate().signum() < 0 || l.rate().stripTrailingZeros().scale() > 2) {
      throw fail(l, "enter the purchase rate");
    }
    if (l.mrp() != null && (l.mrp().signum() < 0 || l.mrp().stripTrailingZeros().scale() > 2)) {
      throw fail(l, "the MRP is not a valid amount");
    }
    boolean general = "GENERAL".equals(l.itemType());
    if (!general && (l.batchNo() == null || l.batchNo().isBlank())) {
      throw fail(l, "enter the batch number");
    }
    if ("MEDICINE".equals(l.itemType()) && l.expiryDate() == null) {
      throw fail(l, "a medicine needs its expiry date");
    }
    if ("LAB".equals(l.itemType()) && l.expiryDate() == null) {
      throw fail(l, "a lab item needs its expiry date");
    }
    if (l.mfgDate() != null
        && (l.mfgDate().isAfter(today)
            || l.expiryDate() != null && !l.mfgDate().isBefore(l.expiryDate()))) {
      throw fail(l, "the manufacturing date must be before today and before expiry");
    }
  }

  /** Reasons the owner must approve the bill (source §7.4); empty means it posts at once. */
  public static List<String> exceptions(
      boolean supplierActive, List<Line> lines, BigDecimal total, LocalDate today, Limits limits) {
    List<String> out = new ArrayList<>();
    if (!supplierActive) {
      out.add("Supplier is inactive");
    }
    LocalDate shortDate = today.plusDays(limits.shortDatedDays());
    for (Line l : lines) {
      if (l.expiryDate() != null && !l.expiryDate().isAfter(today)) {
        out.add("Line " + l.no() + ": batch already expired");
      } else if (l.expiryDate() != null && !l.expiryDate().isAfter(shortDate)) {
        out.add(
            "Line "
                + l.no()
                + ": short-dated (expires within "
                + limits.shortDatedDays()
                + " days)");
      }
      BigDecimal diff = l.receivedQty().subtract(l.invoiceQty()).abs();
      BigDecimal pct = diff.multiply(HUNDRED).divide(l.invoiceQty(), 2, RoundingMode.HALF_UP);
      if (pct.compareTo(limits.discrepancyPct()) > 0) {
        out.add(
            "Line "
                + l.no()
                + ": received differs from invoice by "
                + pct.stripTrailingZeros().toPlainString()
                + "%");
      }
    }
    if (total.compareTo(limits.highValueBill()) > 0) {
      out.add("Bill above Rs " + limits.highValueBill().toPlainString());
    }
    return out;
  }

  /** Line value before tax, and its GST. */
  public static BigDecimal amount(BigDecimal qty, BigDecimal rate) {
    return qty.multiply(rate).setScale(2, RoundingMode.HALF_UP);
  }

  public static BigDecimal tax(BigDecimal amount, BigDecimal gstPct) {
    return amount.multiply(gstPct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
  }

  public static String batchNo(String typed, String itemType, String grnNo) {
    if ("GENERAL".equals(itemType) && (typed == null || typed.isBlank())) {
      return grnNo;
    }
    return typed.strip().toUpperCase(Locale.ROOT);
  }

  static boolean whole(BigDecimal q) {
    return q != null
        && q.signum() > 0
        && q.stripTrailingZeros().scale() <= 0
        && q.compareTo(MAX_QTY) <= 0;
  }

  private static BusinessRuleException fail(Line l, String why) {
    return new BusinessRuleException(StoreError.LINE, l.no(), why);
  }
}
