package com.nallam.hms.store.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** What the store screens read. */
public final class StoreViews {

  private StoreViews() {}

  public record GrnLine(
      int lineNo,
      long itemId,
      String itemName,
      String unit,
      String batchNo,
      LocalDate mfgDate,
      LocalDate expiryDate,
      BigDecimal invoiceQty,
      BigDecimal receivedQty,
      BigDecimal rate,
      BigDecimal mrp,
      BigDecimal gstPct,
      BigDecimal gstAmount,
      BigDecimal amount) {}

  public record Grn(
      long id,
      String grnNo,
      String supplier,
      String invoiceNo,
      LocalDate invoiceDate,
      String docsNote,
      BigDecimal subtotal,
      BigDecimal tax,
      BigDecimal total,
      BigDecimal billTotal,
      BigDecimal billDiff,
      String exceptions,
      String status,
      LocalDateTime createdAt,
      String createdBy,
      LocalDateTime postedAt,
      List<GrnLine> lines) {}

  public record GrnRow(
      long id,
      String grnNo,
      String supplier,
      String invoiceNo,
      LocalDate invoiceDate,
      BigDecimal total,
      BigDecimal billDiff,
      String status,
      String exceptions,
      LocalDateTime createdAt,
      String createdBy) {}

  public record InvoiceCheck(boolean received) {}

  /** GST and the last purchase of an item; the last three are empty when it was never bought. */
  public record Price(
      long itemId,
      BigDecimal gstPct,
      BigDecimal lastRate,
      LocalDate lastDate,
      String lastSupplier) {}

  public record BatchRow(
      long batchId,
      String batchNo,
      LocalDate expiryDate,
      BigDecimal mrp,
      BigDecimal rate,
      BigDecimal qty,
      boolean quarantined) {}

  /**
   * One item on a shelf with its flags (K09 §8). {@code usable} leaves out expired and quarantined
   * stock; low is judged on it.
   */
  public record ShelfItem(
      long itemId,
      String code,
      String name,
      String type,
      String unit,
      boolean active,
      BigDecimal qty,
      BigDecimal usable,
      BigDecimal reorderLevel,
      LocalDate nearestExpiry,
      boolean low,
      boolean out,
      boolean expiring,
      boolean expired,
      List<BatchRow> batches) {}

  /** {@code waitingBills}: bills for this shelf the owner has not decided yet, so not in stock. */
  public record Shelf(String place, int waitingBills, List<ShelfItem> items) {}

  public record RefillSuggestion(
      long itemId,
      String name,
      String unit,
      BigDecimal pharmacyQty,
      BigDecimal reorderLevel,
      BigDecimal storeQty) {}

  public record TransferRow(
      long id,
      String transferNo,
      String from,
      String to,
      String note,
      LocalDateTime at,
      String by,
      List<TransferLine> lines) {}

  public record TransferLine(String itemName, String batchNo, BigDecimal qty) {}

  public record AdjustmentRow(
      long id,
      String adjNo,
      String place,
      String itemName,
      String batchNo,
      BigDecimal systemQty,
      BigDecimal physicalQty,
      String reason,
      String description,
      boolean highValue,
      String status,
      LocalDateTime requestedAt,
      String requestedBy) {}

  public record HistoryRow(
      long id,
      LocalDateTime at,
      String itemName,
      String batchNo,
      String place,
      String type,
      BigDecimal qtyIn,
      BigDecimal qtyOut,
      BigDecimal balanceAfter,
      String ref,
      String by) {}

  public record HistoryPage(List<HistoryRow> rows, long total, int page, int size) {}

  public record RequestLine(long itemId, String itemName, String unit, BigDecimal askedQty) {}

  public record IssueLine(
      long batchId,
      String itemName,
      String batchNo,
      BigDecimal issuedQty,
      BigDecimal receivedQty) {}

  public record RequestView(
      long id,
      String requestNo,
      String place,
      String placeCode,
      String status,
      String note,
      String answer,
      String receiverName,
      LocalDateTime requestedAt,
      String requestedBy,
      LocalDateTime issuedAt,
      String issuedBy,
      LocalDateTime receivedAt,
      boolean mine,
      List<RequestLine> lines,
      List<IssueLine> issued) {}

  public record Place(long id, String code, String name) {}

  public record Option(long id, String code, String name, String type, String unit) {}
}
