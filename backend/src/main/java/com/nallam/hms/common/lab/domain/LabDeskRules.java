package com.nallam.hms.common.lab.domain;

import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import java.util.Comparator;
import java.util.Set;

/** The collection desk's rules (docs/modules/07-lab-part2.md §5–§6, K11 §5–§6). */
public final class LabDeskRules {

  /** Where the sample is drawn; only the OPD room has tokens on the waiting-room screen. */
  public enum Point {
    OPD,
    CASUALTY
  }

  /** The step a visit waits at on the Lab Worklist. */
  public enum Stage {
    HOLD,
    COLLECT,
    RECEIVE,
    NONE
  }

  /** LR-3: the label the lab sees and whether a sample may be drawn. */
  public record Gate(String label, String tone, boolean cleared) {}

  /** What the rules need to know about one visit. */
  public record Facts(
      boolean visitOpen,
      String billStatus,
      String credit,
      boolean released,
      int tubes,
      int collected,
      int onTheWay) {}

  private static final Set<String> BILL_GOING = Set.of("CANCEL_PENDING", "REFUND_DUE", "CANCELLED");

  private LabDeskRules() {}

  /** The bill is on its way to being cancelled or refunded, so the lab does no more work on it. */
  public static boolean billGoing(String billStatus) {
    return billStatus != null && BILL_GOING.contains(billStatus);
  }

  /** K11 §5, evaluated live: paying or approving credit opens the gate at once. */
  public static Gate gate(Facts f) {
    if (!f.visitOpen()) {
      return new Gate("Cancelled", "muted", false);
    }
    if (f.billStatus() == null || BILL_GOING.contains(f.billStatus())) {
      return new Gate("Bill being cancelled", "muted", false);
    }
    if (f.released() && "EMERGENCY".equals(f.credit())) {
      return new Gate("Emergency", "warning", true);
    }
    if (f.released() && "APPROVED".equals(f.credit())) {
      return new Gate("Credit approved", "info", true);
    }
    if (f.released() && "PAID".equals(f.billStatus())) {
      return new Gate("Paid", "success", true);
    }
    if ("PENDING".equals(f.credit())) {
      return new Gate("Credit awaiting owner", "purple", false);
    }
    return new Gate("Payment pending", "warning", false);
  }

  /** Emergency samples are drawn in casualty and never called on the waiting-room screen. */
  public static Point point(String credit) {
    return "EMERGENCY".equals(credit) ? Point.CASUALTY : Point.OPD;
  }

  public static Stage stage(Facts f) {
    boolean toCollect = f.collected() < f.tubes();
    if (f.visitOpen() && toCollect && !gate(f).cleared()) {
      return Stage.HOLD;
    }
    if (f.visitOpen() && toCollect) {
      return Stage.COLLECT;
    }
    if (f.onTheWay() > 0) {
      return Stage.RECEIVE;
    }
    return Stage.NONE;
  }

  /**
   * K11 §6: the waiting-room screen shows only today's counter tokens that are cleared and still
   * have a tube to draw — never casualty, never names.
   */
  public static boolean onDisplay(Facts f, Point point) {
    return point == Point.OPD && stage(f) == Stage.COLLECT;
  }

  /** STAT → Urgent → Routine, then the token number, then the order they came in. */
  public static <T> Comparator<T> queue(
      java.util.function.Function<T, Priority> priority,
      java.util.function.Function<T, String> token,
      java.util.function.ToLongFunction<T> id) {
    return Comparator.<T>comparingInt(t -> rank(priority.apply(t)))
        .thenComparingInt(t -> tokenNo(token.apply(t)))
        .thenComparingLong(id);
  }

  static int rank(Priority p) {
    if (p == null) {
      return 2;
    }
    return switch (p) {
      case STAT -> 0;
      case URGENT -> 1;
      case ROUTINE -> 2;
    };
  }

  /** "L-009" → 9; a token without digits sorts last. */
  static int tokenNo(String token) {
    if (token == null) {
      return Integer.MAX_VALUE;
    }
    String digits = token.replaceAll("\\D", "");
    return digits.isEmpty() ? Integer.MAX_VALUE : Integer.parseInt(digits);
  }
}
