package com.nallam.hms.common.shifts.domain;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The cash sums of K19 §7 and the shift settings' formats (K13 §2). Pure, so table-tested. */
public final class CashRules {

  public static final List<Integer> DEFAULT_DENOMINATIONS =
      List.of(500, 200, 100, 50, 20, 10, 5, 2, 1);

  public static final List<Slot> DEFAULT_SLOTS =
      List.of(new Slot("Morning", 8, 14), new Slot("Evening", 14, 20), new Slot("Night", 20, 8));

  /** More notes of one value than any drawer holds is a typing slip, not a count. */
  static final int MAX_PIECES = 100_000;

  private static final Pattern SLOT =
      Pattern.compile("^\\s*(.{1,30}?)\\s+(\\d{1,2})-(\\d{1,2})\\s*$");

  /** A named part of the day; Night runs past midnight (start after end). */
  public record Slot(String name, int startHour, int endHour) {

    public boolean contains(int hour) {
      return startHour < endHour
          ? hour >= startHour && hour < endHour
          : hour >= startHour || hour < endHour;
    }
  }

  private CashRules() {}

  /** Σ (note value × count); every value must be one of the listed ones (K19 §7). */
  public static BigDecimal denominationTotal(Map<Integer, Integer> counts, List<Integer> allowed) {
    long total = 0;
    for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
      Integer value = e.getKey();
      Integer count = e.getValue();
      if (value == null
          || count == null
          || !allowed.contains(value)
          || count < 0
          || count > MAX_PIECES) {
        throw new BusinessRuleException(ShiftError.BAD_COUNT);
      }
      total += (long) value * count;
    }
    return BigDecimal.valueOf(total).setScale(2);
  }

  /** Opening float + cash in − cash out (K19 §7). */
  public static BigDecimal expectedCash(
      BigDecimal openingFloat, BigDecimal cashIn, BigDecimal cashOut) {
    return openingFloat.add(cashIn).subtract(cashOut).setScale(2);
  }

  /** A difference beyond the tolerance needs a written reason (K13 §2). */
  public static boolean noteRequired(BigDecimal difference, BigDecimal tolerance) {
    return difference.abs().compareTo(tolerance) > 0;
  }

  /** "500,200,…" from the setting; a broken setting falls back to the Indian notes and coins. */
  public static List<Integer> denominations(String setting) {
    if (setting == null || setting.isBlank()) {
      return DEFAULT_DENOMINATIONS;
    }
    List<Integer> values = new ArrayList<>();
    for (String part : setting.split(",")) {
      try {
        int v = Integer.parseInt(part.strip());
        if (v <= 0 || values.contains(v)) {
          return DEFAULT_DENOMINATIONS;
        }
        values.add(v);
      } catch (NumberFormatException e) {
        return DEFAULT_DENOMINATIONS;
      }
    }
    values.sort((a, b) -> b - a);
    return List.copyOf(values);
  }

  /** "Morning 08-14,Evening 14-20,Night 20-08" from the setting, with the same fallback rule. */
  public static List<Slot> slots(String setting) {
    if (setting == null || setting.isBlank()) {
      return DEFAULT_SLOTS;
    }
    List<Slot> slots = new ArrayList<>();
    for (String part : setting.split(",")) {
      Matcher m = SLOT.matcher(part);
      if (!m.matches()) {
        return DEFAULT_SLOTS;
      }
      int start = Integer.parseInt(m.group(2));
      int end = Integer.parseInt(m.group(3));
      if (start > 23 || end > 24 || start == end) {
        return DEFAULT_SLOTS;
      }
      slots.add(new Slot(m.group(1).strip(), start, end));
    }
    return List.copyOf(slots);
  }

  /** The slot this hour falls in; the first slot when the list leaves the hour uncovered. */
  public static Slot slotAt(List<Slot> slots, int hour) {
    return slots.stream().filter(s -> s.contains(hour)).findFirst().orElse(slots.getFirst());
  }
}
