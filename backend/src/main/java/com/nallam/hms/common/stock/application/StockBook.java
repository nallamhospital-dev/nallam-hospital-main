package com.nallam.hms.common.stock.application;

import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.common.stock.domain.StockError;
import com.nallam.hms.common.stock.domain.StockRules;
import com.nallam.hms.common.stock.infrastructure.StockStore;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link StockLedger}: the movement row and the balance change are one unit of work. */
@Service
class StockBook implements StockLedger {

  private static final Logger log = LoggerFactory.getLogger(StockBook.class);

  /** Movements that hand a batch on to someone; write-offs and returns of it stay allowed. */
  private static final java.util.Set<MovementType> BLOCKED_WHEN_QUARANTINED =
      java.util.EnumSet.of(
          MovementType.TRANSFER_OUT,
          MovementType.SALE,
          MovementType.IP_ISSUE,
          MovementType.PLACE_USE);

  private final StockStore store;
  private final BusinessDateService businessDate;
  private final CurrentUser currentUser;
  private final Clock clock;

  StockBook(
      StockStore store, BusinessDateService businessDate, CurrentUser currentUser, Clock clock) {
    this.store = store;
    this.businessDate = businessDate;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Movement move(Move m) {
    if (m.type() == null) {
      throw new BusinessRuleException(StockError.BAD_QTY);
    }
    BigDecimal change = StockRules.change(m.qtyIn(), m.qtyOut());
    long item =
        store
            .batchItem(m.batchId())
            .orElseThrow(() -> new BusinessRuleException(StockError.UNKNOWN_BATCH));
    if (item != m.itemId()) {
      throw new BusinessRuleException(StockError.BATCH_OF_OTHER_ITEM);
    }
    if (BLOCKED_WHEN_QUARANTINED.contains(m.type()) && store.quarantined(m.batchId())) {
      throw new BusinessRuleException(StockError.QUARANTINED);
    }
    BigDecimal balance = store.lockBalance(m.batchId(), m.locationId(), m.itemId());
    BigDecimal after = StockRules.apply(balance, change);
    long id =
        store.record(m, after, LocalDateTime.now(clock), businessDate.today(), currentUser.id());
    log.info("Stock moved movementId={} type={} batchId={}", id, m.type(), m.batchId());
    return store.movement(id);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public BigDecimal takeUpTo(
      long itemId,
      long locationId,
      BigDecimal qty,
      MovementType type,
      String refType,
      Long refId,
      String reason) {
    BigDecimal left = qty;
    for (BatchStock b : suggestFefo(itemId, locationId, null)) {
      BigDecimal take = store.lockBalance(b.batchId(), locationId, itemId).min(left);
      if (take.signum() > 0) {
        move(new Move(itemId, b.batchId(), locationId, type, null, take, refType, refId, reason));
        left = left.subtract(take);
      }
      if (left.signum() == 0) {
        break;
      }
    }
    return qty.subtract(left);
  }

  @Override
  @Transactional(readOnly = true)
  public List<Balance> balancesAt(long locationId) {
    return store.balancesAt(locationId);
  }

  @Override
  @Transactional(readOnly = true)
  public java.util.Map<Long, BigDecimal> outflow(long locationId, LocalDate from, LocalDate to) {
    return store.outflow(locationId, from, to);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void setQuarantine(long batchId, boolean quarantined) {
    store.setQuarantine(batchId, quarantined);
  }

  @Override
  @Transactional(readOnly = true)
  public java.util.Map<Long, String> batchNumbers(java.util.Collection<Long> batchIds) {
    return store.batchNumbers(batchIds);
  }

  @Override
  @Transactional(readOnly = true)
  public BigDecimal balance(long batchId, long locationId) {
    return store.balance(batchId, locationId);
  }

  @Override
  @Transactional(readOnly = true)
  public List<HistoryLine> history(HistoryFilter filter, int page, int size) {
    return store.history(filter, Math.max(0, page), Math.clamp(size, 1, 200));
  }

  @Override
  @Transactional(readOnly = true)
  public long historyCount(HistoryFilter filter) {
    return store.historyCount(filter);
  }

  @Override
  @Transactional(readOnly = true)
  public BigDecimal available(long itemId, long locationId) {
    return store.available(itemId, locationId);
  }

  @Override
  @Transactional(readOnly = true)
  public List<BatchStock> suggestFefo(long itemId, long locationId, BigDecimal qtyNeeded) {
    return StockRules.fefo(store.batchesAt(itemId, locationId), businessDate.today(), qtyNeeded);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public long findOrCreateBatch(
      long itemId, String batchNo, LocalDate expiryDate, BigDecimal mrp, BigDecimal purchaseRate) {
    String no = batchNo == null ? "" : batchNo.strip().toUpperCase(java.util.Locale.ROOT);
    if (no.isEmpty() || no.length() > 40) {
      throw new BusinessRuleException(StockError.BAD_BATCH);
    }
    return store
        .findBatch(itemId, no, expiryDate)
        .or(
            () ->
                store.insertBatch(
                    itemId,
                    no,
                    expiryDate,
                    mrp,
                    purchaseRate,
                    LocalDateTime.now(clock),
                    currentUser.id()))
        .or(() -> store.findBatch(itemId, no, expiryDate))
        .orElseThrow();
  }
}
