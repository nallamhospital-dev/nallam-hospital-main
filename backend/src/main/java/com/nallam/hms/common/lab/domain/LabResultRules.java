package com.nallam.hms.common.lab.domain;

import com.nallam.hms.masters.api.LabTestCatalog.ParameterRef;
import com.nallam.hms.masters.api.LabTestCatalog.RangeRef;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Result entry rules (docs/modules/07-lab-part2.md slice L2b; K11 §7, source §13.2 and §38.6):
 * which normal range applies (LR-29), the flags, and what a valid result looks like.
 */
public final class LabResultRules {

  public static final int MAX_VALUE_LENGTH = 60;

  /** One result row frozen as entered: the limits used and the name of the range they came from. */
  public record Applied(
      String name,
      String kind,
      String unit,
      BigDecimal low,
      BigDecimal high,
      BigDecimal critLow,
      BigDecimal critHigh,
      String expected,
      String rangeLabel) {}

  private static final Pattern NUMBER =
      Pattern.compile("-?(\\d{1,10}|\\d{1,3}(,\\d{2,3})*,\\d{3})(\\.\\d{1,4})?");

  private LabResultRules() {}

  /** Same rows of the same kind, so saved values still fit the format. */
  public static boolean sameRows(List<Applied> a, List<Applied> b) {
    return a.stream()
        .map(x -> x.name() + "|" + x.kind())
        .toList()
        .equals(b.stream().map(x -> x.name() + "|" + x.kind()).toList());
  }

  /**
   * The most specific matching range wins: narrowest age span, then a pregnancy range, then an
   * exact sex over "any". No match, or an unknown age, uses the row's default limits.
   *
   * @param ageDays age on the collection date, null when not known
   * @param pregnant true only when the patient is known to be pregnant
   */
  public static Applied apply(ParameterRef p, String sex, Integer ageDays, Boolean pregnant) {
    Optional<RangeRef> best =
        ageDays == null
            ? Optional.empty()
            : p.ranges().stream()
                .filter(r -> "ANY".equals(r.sex()) || r.sex().equals(sex))
                .filter(r -> r.ageFromDays() <= ageDays)
                .filter(r -> r.ageToDays() == null || ageDays <= r.ageToDays())
                .filter(r -> !r.pregnant() || Boolean.TRUE.equals(pregnant))
                .min(
                    Comparator.comparingLong(LabResultRules::span)
                        .thenComparing(r -> !r.pregnant())
                        .thenComparing(r -> "ANY".equals(r.sex())));
    if (best.isEmpty()) {
      return new Applied(
          p.name(),
          p.kind(),
          p.unit(),
          p.low(),
          p.high(),
          p.critLow(),
          p.critHigh(),
          p.expected(),
          null);
    }
    RangeRef r = best.get();
    return new Applied(
        p.name(),
        p.kind(),
        p.unit(),
        r.low(),
        r.high(),
        r.critLow() == null ? p.critLow() : r.critLow(),
        r.critHigh() == null ? p.critHigh() : r.critHigh(),
        p.expected(),
        r.label());
  }

  private static long span(RangeRef r) {
    return (r.ageToDays() == null ? Integer.MAX_VALUE : r.ageToDays()) - (long) r.ageFromDays();
  }

  /** Source §13.2, exact: LL, HH, L, H or blank for numbers; A for an unexpected text result. */
  public static String flag(Applied a, String value) {
    if (isNumeric(a)) {
      BigDecimal v = number(a, value);
      if (a.critLow() != null && v.compareTo(a.critLow()) < 0) {
        return "LL";
      }
      if (a.critHigh() != null && v.compareTo(a.critHigh()) > 0) {
        return "HH";
      }
      if (a.low() != null && v.compareTo(a.low()) < 0) {
        return "L";
      }
      if (a.high() != null && v.compareTo(a.high()) > 0) {
        return "H";
      }
      return "";
    }
    if (a.expected() == null || a.expected().isBlank()) {
      return "";
    }
    return a.expected().strip().equalsIgnoreCase(value.strip()) ? "" : "A";
  }

  public static boolean critical(String flag) {
    return "LL".equals(flag) || "HH".equals(flag);
  }

  public static boolean isNumeric(Applied a) {
    return "NUM".equals(a.kind());
  }

  /** LR-5 and the shape of one value; fails with a plain message naming the row. */
  public static String clean(Applied a, String value) {
    String v = value == null ? "" : value.strip();
    if (v.isEmpty()) {
      throw new BusinessRuleException(LabError.RESULT_MISSING, a.name());
    }
    if (v.length() > MAX_VALUE_LENGTH) {
      throw new BusinessRuleException(LabError.RESULT_BAD, a.name());
    }
    if (isNumeric(a)) {
      number(a, v);
    }
    return v;
  }

  /** Commas only as thousands separators (1,50,000): "6,5" is refused, never read as 65. */
  public static BigDecimal number(Applied a, String value) {
    String v = value.strip();
    if (!NUMBER.matcher(v).matches()) {
      throw new BusinessRuleException(LabError.RESULT_BAD, a.name());
    }
    return new BigDecimal(v.replace(",", ""));
  }

  /** "12 – 15 (Adult female)", "70 – 100", "Negative", as the report prints the range used. */
  public static String rangeText(Applied a) {
    String limits;
    if (isNumeric(a)) {
      limits =
          a.low() == null && a.high() == null
              ? ""
              : a.low() == null
                  ? "< " + plain(a.high())
                  : a.high() == null
                      ? "> " + plain(a.low())
                      : plain(a.low()) + " – " + plain(a.high());
    } else {
      limits = a.expected() == null ? "" : a.expected();
    }
    return a.rangeLabel() == null ? limits : limits + " (" + a.rangeLabel() + ")";
  }

  /** Age in whole days on {@code day}; null when the date of birth is not known. */
  public static Integer ageDays(java.time.LocalDate dob, java.time.LocalDate day) {
    if (dob == null || day == null || day.isBefore(dob)) {
      return null;
    }
    return (int) java.time.temporal.ChronoUnit.DAYS.between(dob, day);
  }

  /** The rows that changed between two saves, as "Haemoglobin 4.8 → 1.8". */
  public static List<String> changes(
      List<Applied> rows,
      java.util.Map<String, String> before,
      java.util.Map<String, String> after) {
    return rows.stream()
        .map(Applied::name)
        .filter(n -> before.containsKey(n) && !before.get(n).equals(after.get(n)))
        .map(n -> n + " " + before.get(n) + " → " + after.get(n))
        .toList();
  }

  private static String plain(BigDecimal v) {
    return v.stripTrailingZeros().toPlainString().toLowerCase(Locale.ROOT);
  }
}
