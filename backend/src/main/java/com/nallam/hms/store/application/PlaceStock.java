package com.nallam.hms.store.application;

import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.masters.api.StockCatalog.PlaceRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import com.nallam.hms.store.domain.StoreError;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * My Stock (K09 §5, source §12): a place records what it used — for a patient, for the department,
 * or damaged — and sends unused stock back to the store.
 */
@Service
public class PlaceStock {

  public static final Set<String> USES = Set.of("PATIENT", "DEPARTMENT", "DAMAGED");
  static final String REF_TYPE = "PLACE";

  private final StockRequests requests;
  private final StoreQueries queries;
  private final StockLedger ledger;
  private final StockCatalog catalog;
  private final AuditTrail audit;

  PlaceStock(
      StockRequests requests,
      StoreQueries queries,
      StockLedger ledger,
      StockCatalog catalog,
      AuditTrail audit) {
    this.requests = requests;
    this.queries = queries;
    this.ledger = ledger;
    this.catalog = catalog;
    this.audit = audit;
  }

  @Transactional(readOnly = true)
  public StoreViews.Shelf shelf(String placeCode) {
    return queries.shelf(own(placeCode).code());
  }

  /** Damaged stock needs a note; patient use names the patient or bed in the note. */
  @Transactional
  public StoreViews.Shelf use(
      String placeCode, long batchId, BigDecimal qty, String kind, String note) {
    PlaceRef place = own(placeCode);
    String text = Receiving.tidy(note, 200);
    if (kind == null || !USES.contains(kind)) {
      throw new BusinessRuleException(StoreError.USE, "Choose what the stock was used for");
    }
    if (!"DEPARTMENT".equals(kind) && text == null) {
      throw new BusinessRuleException(
          StoreError.USE, "Add a note: the patient or bed, or what was damaged");
    }
    StockLedger.Balance b = batchAt(place, batchId, qty);
    ledger.move(
        new StockLedger.Move(
            b.itemId(),
            batchId,
            place.id(),
            MovementType.PLACE_USE,
            null,
            qty,
            REF_TYPE,
            null,
            text == null ? kind : kind + ": " + text));
    audit.record(
        "STOCK_USED",
        "BATCH",
        Long.toString(batchId),
        Map.of("place", place.code(), "kind", kind, "qty", qty.toPlainString()));
    return queries.shelf(place.code());
  }

  @Transactional
  public StoreViews.Shelf returnToStore(
      String placeCode, long batchId, BigDecimal qty, String reason) {
    PlaceRef place = own(placeCode);
    String why = Receiving.tidy(reason, 200);
    if (why == null) {
      throw new BusinessRuleException(StoreError.USE, "Say why the stock goes back");
    }
    StockLedger.Balance b = batchAt(place, batchId, qty);
    long store = catalog.place(StockCatalog.CENTRAL_STORE).orElseThrow().id();
    ledger.move(
        new StockLedger.Move(
            b.itemId(),
            batchId,
            place.id(),
            MovementType.TRANSFER_OUT,
            null,
            qty,
            REF_TYPE,
            null,
            why));
    ledger.move(
        new StockLedger.Move(
            b.itemId(), batchId, store, MovementType.RETURN, qty, null, REF_TYPE, null, why));
    audit.record(
        "STOCK_RETURNED_TO_STORE",
        "BATCH",
        Long.toString(batchId),
        Map.of("place", place.code(), "qty", qty.toPlainString()));
    return queries.shelf(place.code());
  }

  private StockLedger.Balance batchAt(PlaceRef place, long batchId, BigDecimal qty) {
    if (qty == null || qty.signum() <= 0 || qty.stripTrailingZeros().scale() > 0) {
      throw new BusinessRuleException(StoreError.USE, "Enter a whole number");
    }
    return ledger.balancesAt(place.id()).stream()
        .filter(x -> x.batchId() == batchId)
        .findFirst()
        .orElseThrow(
            () -> new BusinessRuleException(StoreError.USE, "This batch has no stock here"));
  }

  private PlaceRef own(String code) {
    return requests.myPlaces().stream()
        .filter(
            p ->
                p.code().equals(code)
                    && !StockCatalog.PHARMACY.equals(p.code())
                    && !StockRequests.LAB.equals(p.code()))
        .findFirst()
        .orElseThrow(() -> new PermissionDeniedException(StoreError.NOT_YOUR_PLACE));
  }
}
