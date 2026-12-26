package com.nallam.hms.store.application;

import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.masters.api.StockCatalog.ItemRef;
import com.nallam.hms.masters.api.StockCatalog.PlaceRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.store.domain.StoreError;
import com.nallam.hms.store.infrastructure.MovementDocs;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Store → Pharmacy (K09 §4): the store's shelf goes down and the pharmacy's goes up in one
 * transaction; every line succeeds or none do. Expired batches are never sent.
 */
@Service
public class Transfers {

  static final String REF_TYPE = "TRANSFER";
  private static final BigDecimal MAX_QTY = new BigDecimal("100000");
  private static final Logger log = LoggerFactory.getLogger(Transfers.class);

  public record NewLine(long batchId, BigDecimal qty) {}

  private final MovementDocs docs;
  private final StockLedger ledger;
  private final StockCatalog catalog;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final Clock clock;

  Transfers(
      MovementDocs docs,
      StockLedger ledger,
      StockCatalog catalog,
      NumberService numbers,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      Clock clock) {
    this.docs = docs;
    this.ledger = ledger;
    this.catalog = catalog;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.clock = clock;
  }

  @Transactional
  public StoreViews.TransferRow toPharmacy(List<NewLine> lines, String note) {
    if (lines == null || lines.isEmpty() || lines.size() > 200) {
      throw new BusinessRuleException(StoreError.NO_LINES);
    }
    long from = place(StockCatalog.CENTRAL_STORE);
    long to = place(StockCatalog.PHARMACY);
    LocalDate today = businessDate.today();
    Map<Long, StockLedger.Balance> atStore = new HashMap<>();
    ledger.balancesAt(from).forEach(b -> atStore.put(b.batchId(), b));
    String no = numbers.next(NumberKey.STOCK_TRANSFER, today);
    List<MovementDocs.TransferLine> rows = new ArrayList<>();
    int n = 1;
    for (NewLine l : lines) {
      StockLedger.Balance b = atStore.get(l.batchId());
      if (b == null) {
        throw new BusinessRuleException(
            StoreError.BATCH, n, "this batch has no stock in the store");
      }
      if (l.qty() == null
          || l.qty().signum() <= 0
          || l.qty().stripTrailingZeros().scale() > 0
          || l.qty().compareTo(MAX_QTY) > 0) {
        throw new BusinessRuleException(StoreError.BATCH, n, "send a whole number");
      }
      if (b.expiryDate() != null && !b.expiryDate().isAfter(today)) {
        throw new BusinessRuleException(StoreError.BATCH, n, "an expired batch cannot be sent");
      }
      rows.add(new MovementDocs.TransferLine(n++, b.itemId(), b.batchId(), l.qty()));
    }
    LocalDateTime now = LocalDateTime.now(clock);
    long id =
        docs.insertTransfer(
            no, from, to, Receiving.tidy(note, 200), now, currentUser.id(), today, rows);
    for (MovementDocs.TransferLine r : rows) {
      ledger.move(
          new StockLedger.Move(
              r.itemId(),
              r.batchId(),
              from,
              MovementType.TRANSFER_OUT,
              null,
              r.qty(),
              REF_TYPE,
              id,
              no));
      ledger.move(
          new StockLedger.Move(
              r.itemId(),
              r.batchId(),
              to,
              MovementType.TRANSFER_IN,
              r.qty(),
              null,
              REF_TYPE,
              id,
              no));
    }
    audit.record(
        "STOCK_TRANSFERRED",
        "TRANSFER",
        Long.toString(id),
        Map.of("transferNo", no, "lines", rows.size()));
    log.info("Stock transferred transferId={} lines={}", id, rows.size());
    return history(today, today).stream().filter(t -> t.id() == id).findFirst().orElseThrow();
  }

  /** Pharmacy items at or below their reorder level, with what the store holds (K09 §4). */
  @Transactional(readOnly = true)
  public List<StoreViews.RefillSuggestion> refillSuggestions() {
    Map<Long, BigDecimal> pharmacy = totals(place(StockCatalog.PHARMACY));
    Map<Long, BigDecimal> store = totals(place(StockCatalog.CENTRAL_STORE));
    return catalog.stockItems().stream()
        .filter(i -> !"GENERAL".equals(i.type()))
        .filter(i -> i.reorderLevel() != null && i.reorderLevel().signum() > 0)
        .filter(
            i -> pharmacy.getOrDefault(i.id(), BigDecimal.ZERO).compareTo(i.reorderLevel()) <= 0)
        .filter(i -> store.getOrDefault(i.id(), BigDecimal.ZERO).signum() > 0)
        .map(
            i ->
                new StoreViews.RefillSuggestion(
                    i.id(),
                    i.name(),
                    i.unit(),
                    pharmacy.getOrDefault(i.id(), BigDecimal.ZERO),
                    i.reorderLevel(),
                    store.get(i.id())))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<StoreViews.TransferRow> history(LocalDate from, LocalDate to) {
    List<MovementDocs.Transfer> rows = docs.transfers(from, to);
    if (rows.isEmpty()) {
      return List.of();
    }
    Map<Long, String> places =
        catalog.places().stream().collect(Collectors.toMap(PlaceRef::id, PlaceRef::name));
    Map<Long, String> names =
        userNames.of(rows.stream().map(MovementDocs.Transfer::createdBy).distinct().toList());
    Map<Long, List<MovementDocs.TransferLine>> lines = new HashMap<>();
    rows.forEach(t -> lines.put(t.id(), docs.transferLines(t.id())));
    Map<Long, ItemRef> items =
        catalog
            .items(
                lines.values().stream()
                    .flatMap(List::stream)
                    .map(MovementDocs.TransferLine::itemId)
                    .collect(Collectors.toSet()))
            .stream()
            .collect(Collectors.toMap(ItemRef::id, Function.identity()));
    Map<Long, String> batchNos =
        ledger.batchNumbers(
            lines.values().stream()
                .flatMap(List::stream)
                .map(MovementDocs.TransferLine::batchId)
                .collect(Collectors.toSet()));
    return rows.stream()
        .map(
            t ->
                new StoreViews.TransferRow(
                    t.id(),
                    t.transferNo(),
                    places.getOrDefault(t.fromLocation(), ""),
                    places.getOrDefault(t.toLocation(), ""),
                    t.note(),
                    t.createdAt(),
                    names.getOrDefault(t.createdBy(), ""),
                    lines.get(t.id()).stream()
                        .map(
                            l ->
                                new StoreViews.TransferLine(
                                    items.containsKey(l.itemId())
                                        ? items.get(l.itemId()).name()
                                        : "",
                                    batchNos.getOrDefault(l.batchId(), ""),
                                    l.qty()))
                        .toList()))
        .toList();
  }

  /** Usable stock only: expired or quarantined units can be neither sent nor sold. */
  private Map<Long, BigDecimal> totals(long place) {
    LocalDate today = businessDate.today();
    Map<Long, BigDecimal> out = new HashMap<>();
    ledger.balancesAt(place).stream()
        .filter(b -> StoreQueries.usable(b, today))
        .forEach(b -> out.merge(b.itemId(), b.qty(), BigDecimal::add));
    return out;
  }

  private long place(String code) {
    return catalog.place(code).orElseThrow().id();
  }
}
