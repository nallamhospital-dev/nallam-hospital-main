package com.nallam.hms.store.application;

import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.store.domain.StoreError;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Expiry & Batches (K09 §7): quarantine / release, expired write-off, return to supplier. */
@Service
public class BatchActions {

  static final String REF_TYPE = "BATCH";

  private final StockLedger ledger;
  private final StockCatalog catalog;
  private final StoreQueries queries;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;

  BatchActions(
      StockLedger ledger,
      StockCatalog catalog,
      StoreQueries queries,
      BusinessDateService businessDate,
      AuditTrail audit) {
    this.ledger = ledger;
    this.catalog = catalog;
    this.queries = queries;
    this.businessDate = businessDate;
    this.audit = audit;
  }

  @Transactional
  public StoreViews.Shelf quarantine(long batchId, boolean on, String reason) {
    String why = required(reason, "Give a reason");
    StockLedger.Balance b = atStore(batchId);
    if (b.quarantined() == on) {
      throw new BusinessRuleException(
          StoreError.BATCH_ACTION,
          on ? "This batch is already quarantined" : "This batch is not quarantined");
    }
    ledger.setQuarantine(batchId, on);
    audit.record(
        on ? "BATCH_QUARANTINED" : "BATCH_RELEASED",
        "BATCH",
        Long.toString(batchId),
        Map.of("batchNo", b.batchNo(), "reason", why));
    return queries.shelf(StockCatalog.CENTRAL_STORE);
  }

  /** Only a batch past its expiry, and all of what is left of it at the store. */
  @Transactional
  public StoreViews.Shelf writeOffExpired(long batchId) {
    StockLedger.Balance b = atStore(batchId);
    if (b.expiryDate() == null || b.expiryDate().isAfter(businessDate.today())) {
      throw new BusinessRuleException(
          StoreError.BATCH_ACTION, "Only an expired batch can be written off");
    }
    ledger.move(
        new StockLedger.Move(
            b.itemId(),
            batchId,
            store(),
            MovementType.EXPIRY,
            null,
            b.qty(),
            REF_TYPE,
            batchId,
            "Expired"));
    audit.record(
        "BATCH_WRITTEN_OFF",
        "BATCH",
        Long.toString(batchId),
        Map.of("batchNo", b.batchNo(), "qty", b.qty().toPlainString()));
    return queries.shelf(StockCatalog.CENTRAL_STORE);
  }

  @Transactional
  public StoreViews.Shelf returnToSupplier(long batchId, BigDecimal qty, String reason) {
    String why = required(reason, "Give a reason for the return");
    StockLedger.Balance b = atStore(batchId);
    if (qty == null
        || qty.signum() <= 0
        || qty.stripTrailingZeros().scale() > 0
        || qty.compareTo(b.qty()) > 0) {
      throw new BusinessRuleException(
          StoreError.BATCH_ACTION, "Return a whole number, at most what the store holds");
    }
    ledger.move(
        new StockLedger.Move(
            b.itemId(),
            batchId,
            store(),
            MovementType.SUPPLIER_RETURN,
            null,
            qty,
            REF_TYPE,
            batchId,
            why));
    audit.record(
        "BATCH_RETURNED_TO_SUPPLIER",
        "BATCH",
        Long.toString(batchId),
        Map.of("batchNo", b.batchNo(), "qty", qty.toPlainString()));
    return queries.shelf(StockCatalog.CENTRAL_STORE);
  }

  private StockLedger.Balance atStore(long batchId) {
    return ledger.balancesAt(store()).stream()
        .filter(b -> b.batchId() == batchId)
        .findFirst()
        .orElseThrow(
            () ->
                new BusinessRuleException(
                    StoreError.BATCH_ACTION, "This batch has no stock in the store"));
  }

  private long store() {
    return catalog.place(StockCatalog.CENTRAL_STORE).orElseThrow().id();
  }

  private static String required(String text, String message) {
    String t = Receiving.tidy(text, 200);
    if (t == null) {
      throw new BusinessRuleException(StoreError.BATCH_ACTION, message);
    }
    return t;
  }
}
