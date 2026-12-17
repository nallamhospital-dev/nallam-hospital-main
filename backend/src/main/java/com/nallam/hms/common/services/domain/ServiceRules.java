package com.nallam.hms.common.services.domain;

import com.nallam.hms.common.bills.domain.BillStatus;
import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import java.math.BigDecimal;
import java.util.Set;

/** The Services rules of K08 §1 and D-056, with no database: easy to test on their own. */
public final class ServiceRules {

  /** Price-list categories the Service Counter performs (D-056 Q1). */
  public static final Set<String> COUNTER_CATEGORIES =
      Set.of("INVESTIGATION", "PROCEDURE", "NURSING_SERVICE", "OTHER");

  public static final int MAX_UNITS = 10;
  public static final int MAX_NOTES = 300;

  private ServiceRules() {}

  /** What the counter may see: the K08 access label, its badge tone and whether work may start. */
  public record Access(String label, String tone, boolean ok) {}

  /** LAB rows become lab items, counter rows service items; anything else makes no order item. */
  public static ItemKind kindFor(String category) {
    if ("LAB".equals(category)) {
      return ItemKind.LAB;
    }
    return COUNTER_CATEGORIES.contains(category) ? ItemKind.SERVICE : null;
  }

  /** One unit is one order item (K08), so a test or service is counted in whole units only. */
  public static boolean wholeUnits(BigDecimal qty) {
    return qty != null && qty.signum() > 0 && qty.stripTrailingZeros().scale() <= 0;
  }

  /**
   * K08 access table. {@code bill} and {@code credit} are null while the item is not billed.
   * Released items are PAID (paid in full, approved credit or emergency); a bill on its way to
   * cancellation stops the work until the owner decides.
   */
  public static Access access(ItemStatus item, BillStatus bill, String credit) {
    if (item == ItemStatus.CANCELLED) {
      return new Access("Cancelled", "muted", false);
    }
    if (item == ItemStatus.COMPLETED) {
      return new Access("Done", "success", false);
    }
    if (item == ItemStatus.REQUESTED || bill == null) {
      return new Access("Not billed", "danger", false);
    }
    if (bill == BillStatus.CANCEL_PENDING
        || bill == BillStatus.REFUND_DUE
        || bill == BillStatus.CANCELLED) {
      return new Access("Bill being cancelled", "muted", false);
    }
    boolean released = item == ItemStatus.PAID || item == ItemStatus.IN_PROGRESS;
    if (released && "EMERGENCY".equals(credit)) {
      return new Access("Emergency", "warning", true);
    }
    if (released && "APPROVED".equals(credit)) {
      return new Access("Credit approved", "info", true);
    }
    if (released && bill == BillStatus.PAID) {
      return new Access("Paid", "success", true);
    }
    if ("PENDING".equals(credit)) {
      return new Access("Credit awaiting owner", "purple", false);
    }
    return new Access("Payment pending", "warning", false);
  }

  /** Trimmed, single-spaced text, or null when empty; {@code max} characters at most. */
  public static String tidy(String text, int max) {
    if (text == null || text.isBlank()) {
      return null;
    }
    String t = text.strip().replaceAll("\\s+", " ");
    return t.length() > max ? t.substring(0, max) : t;
  }
}
