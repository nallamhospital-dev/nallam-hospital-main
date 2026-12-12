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

  Movement move(Move move);

  /** Sum over every batch of the item at the place. */
  BigDecimal available(long itemId, long locationId);

  /**
   * First expiry first (FEFO): batches with stock at the place, not yet expired, earliest expiry
   * first, until {@code qtyNeeded} is covered (all of them when it is null).
   */
  List<BatchStock> suggestFefo(long itemId, long locationId, BigDecimal qtyNeeded);

  /** Finds the batch of this item by number, or adds it; an existing batch keeps its details. */
  long findOrCreateBatch(
      long itemId, String batchNo, LocalDate expiryDate, BigDecimal mrp, BigDecimal purchaseRate);
}
