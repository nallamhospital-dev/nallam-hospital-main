package com.nallam.hms.common.payments.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Takes money in and pays it out as numbered receipts (K07 §8, K17 RCT-yyyy-NNNNNN). It runs inside
 * the caller's transaction, so the bill, its payment and its audit line are saved together. The
 * caller checks its own permission and writes its own audit line (it knows what was paid for).
 */
public interface PaymentService {

  /** One mode of a receipt; a split payment has several. */
  record Part(PaymentMode mode, BigDecimal amount, BigDecimal tendered, String reference) {}

  /** What a payment is for; the ids are optional and point at the caller's own records. */
  record Purpose(
      PaymentKind kind,
      PaymentSource source,
      Long patientId,
      Long billId,
      Long admissionId,
      String refType,
      Long refId) {}

  record ReceiptPart(
      int partNo,
      PaymentMode mode,
      BigDecimal amount,
      BigDecimal tendered,
      BigDecimal changeGiven,
      String reference) {}

  record Receipt(
      String receiptNo,
      PaymentKind kind,
      PaymentSource source,
      Long patientId,
      String refType,
      Long refId,
      BigDecimal total,
      List<ReceiptPart> parts,
      LocalDateTime paidAt,
      LocalDate businessDate,
      long userId,
      Long shiftId) {}

  /** Money in. Needs the caller's open shift (K13 §2). */
  Receipt collect(Purpose purpose, List<Part> parts);

  /**
   * Money out, one mode. A cash refund needs an open shift and may not take the drawer below zero
   * (K13 §5); UPI, card and other may go net negative.
   */
  Receipt refund(Purpose purpose, Part part);

  Optional<Receipt> receipt(String receiptNo);
}
