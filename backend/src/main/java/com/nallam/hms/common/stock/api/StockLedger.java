package com.nallam.hms.common.stock.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Every in and out of stock (AGENTS rule 4). A balance changes only together with a movement row,
 * under a row lock, in the caller's transaction; it can never go below zero.
 */
public interface StockLedger {

  /** Exactly one of {@code qtyIn} and {@code qtyOut} is above zero. */
  record Move(
      long itemId,
      long batchId,
      long locationId,
      MovementType type,
      BigDecimal qtyIn,
      BigDecimal qtyOut,
      String refType,
      Long refId,
      String reason) {}

  record Movement(
      long id,
      LocalDateTime at,
      long itemId,
      long batchId,
      long locationId,
      MovementType type,
      BigDecimal qtyIn,
      BigDecimal qtyOut,
      BigDecimal balanceAfter,
      String refType,
      Long refId) {}

  record BatchStock(long batchId, String batchNo, LocalDate expiryDate, BigDecimal qty) {}

  /** A batch with stock at a place, with its prices (Store Stock, transfers, corrections). */
  record Balance(
      long itemId,
      long batchId,
      String batchNo,
      LocalDate expiryDate,
      BigDecimal mrp,
      BigDecimal purchaseRate,
      BigDecimal qty,
      boolean quarantined) {}

  record HistoryFilter(
      LocalDate from, LocalDate to, Long locationId, Long itemId, MovementType type) {}

  record HistoryLine(
      long id,
      LocalDateTime at,
      long itemId,
      long batchId,
      String batchNo,
      long locationId,
      MovementType type,
      BigDecimal qtyIn,
      BigDecimal qtyOut,
      BigDecimal balanceAfter,
      String refType,
      Long refId,
      long userId,
      String reason) {}

  Movement move(Move move);

  /**
   * Takes up to {@code qty}, first expiry first, never expired or quarantined stock, and gives how
   * much was really taken: less when the place has less. Parallel takers wait for each other, so
   * this never fails because someone else used the stock a moment ago.
   */
  BigDecimal takeUpTo(
      long itemId,
      long locationId,
      BigDecimal qty,
      MovementType type,
      String refType,
      Long refId,
      String reason);

  /** Every batch with stock above zero at the place. */
  List<Balance> balancesAt(long locationId);

  /** A quarantined batch is never sent, sold or issued (K09 §7); stock stays where it is. */
  void setQuarantine(long batchId, boolean quarantined);

  /** Quantity that left the place per item in the period (any movement out). */
  java.util.Map<Long, BigDecimal> outflow(long locationId, LocalDate from, LocalDate to);

  /** Batch numbers by id, for documents that list batches that may be empty now. */
  java.util.Map<Long, String> batchNumbers(java.util.Collection<Long> batchIds);

  /** One batch at one place; zero when it never had stock there. */
  BigDecimal balance(long batchId, long locationId);

  /** Newest first, at most {@code size} rows. */
  List<HistoryLine> history(HistoryFilter filter, int page, int size);

  long historyCount(HistoryFilter filter);

  /** Sum over every batch of the item at the place. */
  BigDecimal available(long itemId, long locationId);

  /**
   * First expiry first (FEFO): batches with stock at the place, not yet expired, earliest expiry
   * first, until {@code qtyNeeded} is covered (all of them when it is null).
   */
  List<BatchStock> suggestFefo(long itemId, long locationId, BigDecimal qtyNeeded);

  /**
   * Finds the batch of this item by number and expiry, or adds it; an existing batch keeps its MRP
   * and rate. The same number with another expiry is another batch, so expired stock never joins
   * good stock.
   */
  long findOrCreateBatch(
      long itemId, String batchNo, LocalDate expiryDate, BigDecimal mrp, BigDecimal purchaseRate);
}
