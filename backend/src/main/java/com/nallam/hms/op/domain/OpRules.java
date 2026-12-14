package com.nallam.hms.op.domain;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** The OP rules with no database: visit type and fee (K05 §3), tokens, vitals, the skip rule. */
public final class OpRules {

  private OpRules() {}

  public enum VisitType {
    NEW,
    REVISIT,
    FOLLOW_UP,
    EMERGENCY
  }

  /** Visit states that still wait for, or sit with, the doctor. */
  public static final List<String> OPEN = List.of("WAITING", "VITALS_DONE", "IN_CONSULTATION");

  /** An earlier visit that counts for the 48-hour rule: paid, not itself a free return. */
  public record PaidVisit(long departmentId, LocalDateTime at) {}

  public record Decision(VisitType type, BigDecimal fee) {}

  /**
   * Emergency first; then a free return when a paid consultation in the same department lies within
   * {@code freeHours} (the end included); then revisit if the patient saw this doctor before;
   * otherwise new.
   */
  public static Decision decide(
      boolean emergency,
      BigDecimal emergencyFee,
      long departmentId,
      LocalDateTime now,
      List<PaidVisit> paidVisits,
      int freeHours,
      boolean seenDoctorBefore,
      BigDecimal newFee,
      BigDecimal revisitFee) {
    if (emergency) {
      return new Decision(VisitType.EMERGENCY, emergencyFee);
    }
    Optional<LocalDateTime> last =
        paidVisits.stream()
            .filter(v -> v.departmentId() == departmentId)
            .map(PaidVisit::at)
            .max(LocalDateTime::compareTo);
    if (last.isPresent()
        && Duration.between(last.get(), now).compareTo(Duration.ofHours(freeHours)) <= 0) {
      return new Decision(VisitType.FOLLOW_UP, BigDecimal.ZERO.setScale(2));
    }
    return seenDoctorBefore
        ? new Decision(VisitType.REVISIT, revisitFee)
        : new Decision(VisitType.NEW, newFee);
  }

  /** {@code GM-012}: the department code, then the day's running number for the doctor. */
  public static String token(String departmentCode, int no) {
    String prefix = departmentCode == null || departmentCode.isBlank() ? "OP" : departmentCode;
    return "%s-%03d".formatted(prefix, no);
  }

  private static final Pattern BP = Pattern.compile("^(\\d{2,3})/(\\d{2,3})$");

  /**
   * Checks the nurse's vitals (K05 §4) and returns them tidied, with the BMI worked out when weight
   * and height are both given. At least one reading is needed.
   */
  public static Map<String, String> vitals(Map<String, String> in) {
    Map<String, String> out = new LinkedHashMap<>();
    if (in != null) {
      in.forEach(
          (k, v) -> {
            if (v != null && !v.isBlank()) {
              out.put(k, v.strip());
            }
          });
    }
    out.keySet()
        .retainAll(List.of("bp", "pulse", "temp", "spo2", "rr", "weight", "height", "grbs"));
    if (out.isEmpty()) {
      throw new BusinessRuleException(OpError.VITALS, "Enter at least one reading");
    }
    String bp = out.get("bp");
    if (bp != null) {
      var m = BP.matcher(bp);
      if (!m.matches() || Integer.parseInt(m.group(1)) <= Integer.parseInt(m.group(2))) {
        throw new BusinessRuleException(
            OpError.VITALS, "Write BP as systolic/diastolic, e.g. 120/80");
      }
    }
    range(out, "pulse", 20, 250, "Pulse");
    range(out, "temp", 90, 110, "Temperature (°F)");
    range(out, "spo2", 50, 100, "SpO₂");
    range(out, "rr", 5, 60, "Respiratory rate");
    range(out, "weight", 1, 300, "Weight (kg)");
    range(out, "height", 30, 250, "Height (cm)");
    range(out, "grbs", 20, 600, "GRBS");
    if (out.containsKey("weight") && out.containsKey("height")) {
      BigDecimal m = new BigDecimal(out.get("height")).movePointLeft(2);
      BigDecimal bmi =
          new BigDecimal(out.get("weight")).divide(m.multiply(m), 1, RoundingMode.HALF_UP);
      out.put("bmi", bmi.toPlainString());
    } else {
      out.remove("bmi");
    }
    return out;
  }

  private static void range(Map<String, String> v, String key, int min, int max, String label) {
    String s = v.get(key);
    if (s == null) {
      return;
    }
    BigDecimal n;
    try {
      n = new BigDecimal(s);
    } catch (NumberFormatException e) {
      throw new BusinessRuleException(OpError.VITALS, label + " must be a number");
    }
    if (n.compareTo(BigDecimal.valueOf(min)) < 0 || n.compareTo(BigDecimal.valueOf(max)) > 0) {
      throw new BusinessRuleException(
          OpError.VITALS, "%s must be between %d and %d".formatted(label, min, max));
    }
  }

  /**
   * Where a skipped patient goes (K05 §5): {@code places} back in the waiting order, or to the end.
   * {@code orders} is the waiting queue's order values, first to last, the skipped one included.
   */
  public static int orderAfterSkip(List<Integer> orders, int current, int places) {
    int at = orders.indexOf(current);
    int target = at + places;
    if (at < 0 || target >= orders.size() - 1) {
      return orders.isEmpty() ? current + 1000 : orders.getLast() + 1000;
    }
    return orders.get(target) + (orders.get(target + 1) - orders.get(target)) / 2;
  }

  /** Quantity to sell for a prescription line: dose units per day × days, at least one. */
  public static BigDecimal quantity(String frequency, int days) {
    int perDay = 0;
    if (frequency != null) {
      for (String part : frequency.split("-")) {
        try {
          perDay += Integer.parseInt(part.strip());
        } catch (NumberFormatException e) {
          perDay += 0;
        }
      }
    }
    return BigDecimal.valueOf(Math.max(1, perDay) * (long) Math.max(1, days));
  }
}
