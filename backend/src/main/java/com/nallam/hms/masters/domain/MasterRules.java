package com.nallam.hms.masters.domain;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** The checks shared by every master (docs/modules/03-masters.md §5), free of the database. */
public final class MasterRules {

  public static final BigDecimal MAX_RATE = new BigDecimal("9999999.99");
  public static final Set<BigDecimal> GST_RATES =
      Set.of(
          BigDecimal.ZERO,
          BigDecimal.valueOf(5),
          BigDecimal.valueOf(12),
          BigDecimal.valueOf(18),
          BigDecimal.valueOf(28));

  /** GSTIN: state code, PAN, entity number, the letter Z, check character. */
  public static final Pattern GSTIN =
      Pattern.compile("^\\d{2}[A-Z]{5}\\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");

  private static final Set<String> RESERVED_PREFIXES = Set.of("CON-", "BED-", "NUR-");

  private MasterRules() {}

  /** Codes are compared and stored in capitals, without surrounding spaces (M-1). */
  public static String code(String raw) {
    return raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
  }

  public static boolean reservedCode(String code) {
    return RESERVED_PREFIXES.stream().anyMatch(code::startsWith);
  }

  /** M-2: a rate of 0 or more, two decimals at most, below one crore. */
  public static BigDecimal rate(BigDecimal value) {
    if (value == null
        || value.signum() < 0
        || value.compareTo(MAX_RATE) > 0
        || value.stripTrailingZeros().scale() > 2) {
      throw new BusinessRuleException(MasterError.BAD_RATE);
    }
    return value.setScale(2);
  }

  public static boolean gst(BigDecimal pct) {
    return pct != null && GST_RATES.stream().anyMatch(g -> g.compareTo(pct) == 0);
  }

  /** Text tidied for storage: trimmed, inner runs of spaces made single, blank becomes null. */
  public static String text(String raw) {
    if (raw == null) {
      return null;
    }
    String clean = raw.strip().replaceAll("\\s+", " ");
    return clean.isEmpty() ? null : clean;
  }

  /** Brand plus strength in lower case: the same item cannot be added twice (M-6). */
  public static String itemKey(String brand, String strength) {
    String b = text(brand);
    String s = text(strength);
    return ((b == null ? "" : b) + "|" + (s == null ? "" : s)).toLowerCase(Locale.ROOT);
  }
}
