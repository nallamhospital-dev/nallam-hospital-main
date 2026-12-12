package com.nallam.hms.common.payments.domain;

import com.nallam.hms.common.payments.api.PaymentMode;
import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.regex.Pattern;

/** Checks on the money a counter types in. Pure, so table-tested. */
public final class PaymentRules {

  static final int MAX_PARTS = 4;
  static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000.00");
  private static final Pattern REFERENCE = Pattern.compile("^[A-Za-z0-9/-]{4,40}$");

  /** A part as it will be stored: amounts to paise, the reference tidied, the change worked out. */
  public record CleanPart(
      PaymentMode mode,
      BigDecimal amount,
      BigDecimal tendered,
      BigDecimal changeGiven,
      String reference) {}

  private PaymentRules() {}

  public static List<CleanPart> clean(List<Part> parts) {
    if (parts == null || parts.isEmpty()) {
      throw new BusinessRuleException(PaymentError.NO_PARTS);
    }
    if (parts.size() > MAX_PARTS) {
      throw new BusinessRuleException(PaymentError.TOO_MANY_PARTS);
    }
    return parts.stream().map(PaymentRules::clean).toList();
  }

  public static CleanPart clean(Part p) {
    if (p == null || p.mode() == null || !isMoney(p.amount())) {
      throw new BusinessRuleException(PaymentError.BAD_AMOUNT);
    }
    BigDecimal amount = p.amount().setScale(2, RoundingMode.UNNECESSARY);
    String reference = p.reference() == null ? "" : p.reference().strip();
    // A UPI or card payment can only be matched with the bank statement through its reference.
    if ((p.mode() == PaymentMode.UPI || p.mode() == PaymentMode.CARD)
        && !REFERENCE.matcher(reference).matches()) {
      throw new BusinessRuleException(PaymentError.REFERENCE_REQUIRED, p.mode().name());
    }
    if (!reference.isEmpty() && !REFERENCE.matcher(reference).matches()) {
      throw new BusinessRuleException(PaymentError.REFERENCE_REQUIRED, p.mode().name());
    }
    BigDecimal tendered = null;
    BigDecimal change = null;
    if (p.tendered() != null) {
      if (p.mode() != PaymentMode.CASH) {
        throw new BusinessRuleException(PaymentError.TENDERED_NOT_CASH);
      }
      if (!isMoney(p.tendered())) {
        throw new BusinessRuleException(PaymentError.BAD_AMOUNT);
      }
      tendered = p.tendered().setScale(2, RoundingMode.UNNECESSARY);
      if (tendered.compareTo(amount) < 0) {
        throw new BusinessRuleException(
            PaymentError.TENDERED_SHORT, amount.subtract(tendered).toPlainString());
      }
      change = tendered.subtract(amount);
    }
    return new CleanPart(
        p.mode(), amount, tendered, change, reference.isEmpty() ? null : reference);
  }

  public static BigDecimal total(List<CleanPart> parts) {
    return parts.stream().map(CleanPart::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  /** More than zero, at most ten lakh, and no fraction of a paisa. */
  static boolean isMoney(BigDecimal v) {
    return v != null
        && v.signum() > 0
        && v.compareTo(MAX_AMOUNT) <= 0
        && v.stripTrailingZeros().scale() <= 2;
  }
}
