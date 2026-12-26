package com.nallam.hms.pharmacy.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** What the pharmacy screens read. */
public final class PharmacyViews {

  private PharmacyViews() {}

  public record ShelfBatch(
      long batchId,
      String batchNo,
      LocalDate expiryDate,
      BigDecimal mrp,
      BigDecimal qty,
      boolean expiringSoon) {}

  /** {@code batches}: sellable batches on the pharmacy shelf, first expiry first. */
  public record ShelfItem(
      long itemId,
      String code,
      String name,
      String unit,
      BigDecimal gstPct,
      BigDecimal available,
      List<ShelfBatch> batches) {}

  public record Scan(ShelfItem item, Long batchId) {}

  public record RxItem(
      long orderItemId,
      long itemId,
      String itemName,
      BigDecimal qty,
      String dosage,
      BigDecimal available) {}

  public record Prescription(
      long orderId,
      String orderNo,
      LocalDateTime orderedAt,
      Long doctorId,
      String doctorName,
      List<RxItem> items) {}

  public record Line(
      long id,
      int lineNo,
      long itemId,
      String itemName,
      String batchNo,
      LocalDate expiryDate,
      BigDecimal qty,
      BigDecimal mrp,
      BigDecimal gstPct,
      BigDecimal amount,
      BigDecimal taxable,
      BigDecimal gst,
      BigDecimal returnedQty) {}

  public record ReturnView(
      long id,
      String returnNo,
      String status,
      String reason,
      BigDecimal amount,
      String decisionNote,
      LocalDateTime createdAt) {}

  public record Sale(
      long id,
      String billNo,
      String channel,
      Long patientId,
      String uhid,
      String customerName,
      String customerPhone,
      String doctorName,
      String receiptNo,
      BigDecimal gross,
      BigDecimal roundOff,
      BigDecimal total,
      BigDecimal taxable,
      BigDecimal gst,
      BigDecimal paid,
      BigDecimal refunded,
      BigDecimal refundDue,
      BigDecimal due,
      String status,
      String cancelReason,
      LocalDateTime createdAt,
      String createdByName,
      LocalDate businessDate,
      int version,
      List<Line> lines,
      List<ReturnView> returns) {}

  public record Row(
      long id,
      String billNo,
      String channel,
      String customer,
      BigDecimal total,
      BigDecimal paid,
      BigDecimal refunded,
      String status,
      LocalDateTime createdAt) {}

  /** {@code billed} leaves out cancelled bills; {@code balance} is what is still to be paid. */
  public record PatientSales(long count, BigDecimal billed, BigDecimal balance, List<Row> latest) {}

  public record Page(List<Row> rows, long total, int page, int size) {}

  public record CountItem(long itemId, String itemName, String unit) {}

  public record CountLine(
      long itemId,
      String itemName,
      BigDecimal expected,
      BigDecimal counted,
      BigDecimal difference,
      BigDecimal value,
      String remark) {}

  /** While nothing is submitted only {@code toCount} is filled: the count is blind. */
  public record Count(
      LocalDate date,
      Long id,
      String status,
      BigDecimal shortageValue,
      String countedBy,
      String reviewNote,
      List<CountItem> toCount,
      List<CountLine> lines) {}

  public record Day(
      LocalDate day,
      long bills,
      BigDecimal sales,
      BigDecimal cost,
      BigDecimal margin,
      BigDecimal registered,
      BigDecimal walkIn) {}

  public record TopItem(
      String itemName, BigDecimal qty, BigDecimal sales, BigDecimal cost, BigDecimal margin) {}

  public record Insights(
      LocalDate from,
      LocalDate to,
      BigDecimal sales,
      BigDecimal cost,
      BigDecimal margin,
      BigDecimal registered,
      BigDecimal walkIn,
      long bills,
      List<Day> days,
      List<TopItem> topItems) {}

  public record Receipt(String gstin, String drugLicence, String note) {}
}
