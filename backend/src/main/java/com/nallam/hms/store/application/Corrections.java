package com.nallam.hms.store.application;

import com.nallam.hms.common.approvals.api.ApprovalDecided;
import com.nallam.hms.common.approvals.api.ApprovalService;
import com.nallam.hms.common.approvals.api.ApprovalType;
import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.masters.api.StockCatalog.ItemRef;
import com.nallam.hms.masters.api.StockCatalog.PlaceRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.platform.api.settings.SettingsReader;
import com.nallam.hms.store.domain.StoreError;
import com.nallam.hms.store.infrastructure.MovementDocs;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock Corrections (K09 §6, changed 29 Nov 2026): the store or the pharmacy counts a batch on its
 * own shelf; stock changes only when the Admin or Owner approves (Approvals).
 */
@Service
public class Corrections {

  public static final Set<String> REASONS =
      Set.of("COUNT_MISMATCH", "DAMAGED", "LOST", "FOUND", "EXPIRED_FOUND", "ENTRY_ERROR", "OTHER");

  static final String REF_TYPE = "ADJUSTMENT";
  private static final Logger log = LoggerFactory.getLogger(Corrections.class);

  private final MovementDocs docs;
  private final StockLedger ledger;
  private final StockCatalog catalog;
  private final ApprovalService approvals;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final SettingsReader settings;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final Clock clock;

  Corrections(
      MovementDocs docs,
      StockLedger ledger,
      StockCatalog catalog,
      ApprovalService approvals,
      NumberService numbers,
      BusinessDateService businessDate,
      SettingsReader settings,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      Clock clock) {
    this.docs = docs;
    this.ledger = ledger;
    this.catalog = catalog;
    this.approvals = approvals;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.settings = settings;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.clock = clock;
  }

  @Transactional
  public StoreViews.AdjustmentRow raise(
      String placeCode, long batchId, BigDecimal physical, String reason, String description) {
    PlaceRef place = ownShelf(placeCode);
    String desc = Receiving.tidy(description, 300);
    if (reason == null || !REASONS.contains(reason) || desc == null) {
      throw new BusinessRuleException(StoreError.REASON);
    }
    if (physical == null || physical.signum() < 0 || physical.stripTrailingZeros().scale() > 0) {
      throw new BusinessRuleException(
          StoreError.BATCH, 1, "the counted quantity is a whole number");
    }
    StockLedger.Balance b =
        ledger.balancesAt(place.id()).stream()
            .filter(x -> x.batchId() == batchId)
            .findFirst()
            .orElseThrow(
                () ->
                    new BusinessRuleException(StoreError.BATCH, 1, "this batch has no stock here"));
    if (physical.compareTo(b.qty()) == 0) {
      throw new BusinessRuleException(StoreError.SAME_QTY);
    }
    BigDecimal diff = physical.subtract(b.qty()).abs();
    BigDecimal value = diff.multiply(b.purchaseRate() == null ? BigDecimal.ZERO : b.purchaseRate());
    boolean high =
        diff.compareTo(
                    settings.amount("store.adjustmentQtyThreshold").orElse(BigDecimal.valueOf(50)))
                > 0
            || value.compareTo(
                    settings
                        .amount("store.adjustmentValueThreshold")
                        .orElse(BigDecimal.valueOf(5000)))
                > 0;
    String no = numbers.next(NumberKey.STOCK_ADJUSTMENT, businessDate.today());
    long id =
        docs.insertAdjustment(
            new MovementDocs.Adjustment(
                0,
                no,
                place.id(),
                b.itemId(),
                batchId,
                b.qty(),
                physical,
                reason,
                desc,
                high,
                "PENDING",
                null,
                LocalDateTime.now(clock),
                currentUser.id(),
                0));
    audit.record(
        "STOCK_CORRECTION_RAISED",
        "ADJUSTMENT",
        Long.toString(id),
        Map.of(
            "adjNo", no, "system", b.qty().toPlainString(), "counted", physical.toPlainString()));
    String item =
        catalog.items(List.of(b.itemId())).stream().findFirst().map(ItemRef::name).orElse("");
    Map<String, String> snapshot = new LinkedHashMap<>();
    snapshot.put("Place", place.name());
    snapshot.put("Item", item);
    snapshot.put("Batch", b.batchNo());
    snapshot.put("System qty", b.qty().toPlainString());
    snapshot.put("Counted qty", physical.toPlainString());
    if (high) {
      snapshot.put("High value", "Yes");
    }
    ApprovalService.Requested r =
        approvals.request(
            new ApprovalService.NewRequest(
                ApprovalType.STOCK_CORRECTION,
                REF_TYPE,
                id,
                no,
                null,
                value,
                null,
                reason + ": " + desc,
                snapshot));
    docs.setAdjustmentApproval(id, r.requestId());
    log.info("Stock correction raised adjustmentId={} high={}", id, high);
    return list(null).stream().filter(a -> a.id() == id).findFirst().orElseThrow();
  }

  /** Approved → the difference is posted at that place only; rejected → nothing moves. */
  @EventListener
  public void onDecision(ApprovalDecided d) {
    if (d.type() != ApprovalType.STOCK_CORRECTION || !REF_TYPE.equals(d.refType())) {
      return;
    }
    MovementDocs.Adjustment a = docs.lockAdjustment(d.refId()).orElse(null);
    if (a == null || !"PENDING".equals(a.status())) {
      return;
    }
    if (d.approved()) {
      BigDecimal delta = a.physicalQty().subtract(a.systemQty());
      ledger.move(
          new StockLedger.Move(
              a.itemId(),
              a.batchId(),
              a.locationId(),
              MovementType.ADJUSTMENT,
              delta.signum() > 0 ? delta : null,
              delta.signum() < 0 ? delta.negate() : null,
              REF_TYPE,
              a.id(),
              a.reason()));
    }
    String status = d.approved() ? "APPROVED" : "REJECTED";
    docs.decideAdjustment(a, status);
    audit.record(
        "STOCK_CORRECTION_" + status,
        "ADJUSTMENT",
        Long.toString(a.id()),
        Map.of("adjNo", a.adjNo()));
  }

  @Transactional(readOnly = true)
  public List<StoreViews.AdjustmentRow> list(String status) {
    List<MovementDocs.Adjustment> rows = docs.adjustments(status);
    if (rows.isEmpty()) {
      return List.of();
    }
    Map<Long, ItemRef> items =
        catalog
            .items(rows.stream().map(MovementDocs.Adjustment::itemId).collect(Collectors.toSet()))
            .stream()
            .collect(Collectors.toMap(ItemRef::id, Function.identity()));
    Map<Long, String> places =
        catalog.places().stream().collect(Collectors.toMap(PlaceRef::id, PlaceRef::name));
    Map<Long, String> batches =
        ledger.batchNumbers(
            rows.stream().map(MovementDocs.Adjustment::batchId).collect(Collectors.toSet()));
    Map<Long, String> names =
        userNames.of(rows.stream().map(MovementDocs.Adjustment::requestedBy).distinct().toList());
    return rows.stream()
        .map(
            a ->
                new StoreViews.AdjustmentRow(
                    a.id(),
                    a.adjNo(),
                    places.getOrDefault(a.locationId(), ""),
                    items.containsKey(a.itemId()) ? items.get(a.itemId()).name() : "",
                    batches.getOrDefault(a.batchId(), ""),
                    a.systemQty(),
                    a.physicalQty(),
                    a.reason(),
                    a.description(),
                    a.highValue(),
                    a.status(),
                    a.requestedAt(),
                    names.getOrDefault(a.requestedBy(), "")))
        .toList();
  }

  /** The store corrects the store's shelf; the pharmacy its own (K09 §6). */
  private PlaceRef ownShelf(String code) {
    boolean allowed =
        StockCatalog.CENTRAL_STORE.equals(code) && currentUser.has("store.transfer")
            || StockCatalog.PHARMACY.equals(code) && currentUser.has("pharmacy.bill");
    if (!allowed) {
      throw new PermissionDeniedException(StoreError.PLACE);
    }
    return catalog.place(code).orElseThrow();
  }
}
