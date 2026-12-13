package com.nallam.hms.store.application;

import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.masters.api.StockCatalog.ItemRef;
import com.nallam.hms.masters.api.StockCatalog.PlaceRef;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only store screens: a shelf with its flags, the stock history, pickers. */
@Service
public class StoreQueries {

  private final StockLedger ledger;
  private final StockCatalog catalog;
  private final BusinessDateService businessDate;
  private final SettingsReader settings;
  private final UserNames userNames;

  StoreQueries(
      StockLedger ledger,
      StockCatalog catalog,
      BusinessDateService businessDate,
      SettingsReader settings,
      UserNames userNames) {
    this.ledger = ledger;
    this.catalog = catalog;
    this.businessDate = businessDate;
    this.settings = settings;
    this.userNames = userNames;
  }

  /** Every active item with its stock at the place; low / out / expiring flags (K09 §8). */
  @Transactional(readOnly = true)
  public StoreViews.Shelf shelf(String placeCode) {
    PlaceRef place = catalog.place(placeCode).orElseThrow(NotFoundException::new);
    LocalDate today = businessDate.today();
    LocalDate warn =
        today.plusDays(
            settings.amount("store.expiryWarningDays").orElse(BigDecimal.valueOf(90)).longValue());
    Map<Long, List<StockLedger.Balance>> byItem = new HashMap<>();
    ledger
        .balancesAt(place.id())
        .forEach(b -> byItem.computeIfAbsent(b.itemId(), k -> new ArrayList<>()).add(b));
    List<StoreViews.ShelfItem> items = new ArrayList<>();
    for (ItemRef i : catalog.stockItems()) {
      List<StockLedger.Balance> batches = byItem.getOrDefault(i.id(), List.of());
      BigDecimal qty =
          batches.stream().map(StockLedger.Balance::qty).reduce(BigDecimal.ZERO, BigDecimal::add);
      LocalDate nearest =
          batches.stream()
              .map(StockLedger.Balance::expiryDate)
              .filter(Objects::nonNull)
              .min(Comparator.naturalOrder())
              .orElse(null);
      BigDecimal level = i.reorderLevel() == null ? BigDecimal.ZERO : i.reorderLevel();
      items.add(
          new StoreViews.ShelfItem(
              i.id(),
              i.code(),
              i.name(),
              i.type(),
              i.unit(),
              qty,
              level,
              nearest,
              qty.signum() > 0 && level.signum() > 0 && qty.compareTo(level) <= 0,
              qty.signum() == 0,
              nearest != null && nearest.isAfter(today) && !nearest.isAfter(warn),
              nearest != null && !nearest.isAfter(today),
              batches.stream()
                  .map(
                      b ->
                          new StoreViews.BatchRow(
                              b.batchId(),
                              b.batchNo(),
                              b.expiryDate(),
                              b.mrp(),
                              b.purchaseRate(),
                              b.qty(),
                              b.quarantined()))
                  .toList()));
    }
    return new StoreViews.Shelf(place.name(), items);
  }

  @Transactional(readOnly = true)
  public StoreViews.HistoryPage history(
      LocalDate from, LocalDate to, String placeCode, Long itemId, MovementType type, int page) {
    Long place = placeCode == null ? null : catalog.place(placeCode).map(PlaceRef::id).orElse(-1L);
    StockLedger.HistoryFilter f = new StockLedger.HistoryFilter(from, to, place, itemId, type);
    int size = 50;
    List<StockLedger.HistoryLine> rows = ledger.history(f, page, size);
    Map<Long, String> items =
        catalog
            .items(rows.stream().map(StockLedger.HistoryLine::itemId).collect(Collectors.toSet()))
            .stream()
            .collect(Collectors.toMap(ItemRef::id, ItemRef::name));
    Map<Long, String> places =
        catalog.places().stream().collect(Collectors.toMap(PlaceRef::id, PlaceRef::name));
    Map<Long, String> names =
        rows.isEmpty()
            ? Map.of()
            : userNames.of(rows.stream().map(StockLedger.HistoryLine::userId).distinct().toList());
    return new StoreViews.HistoryPage(
        rows.stream()
            .map(
                h ->
                    new StoreViews.HistoryRow(
                        h.id(),
                        h.at(),
                        items.getOrDefault(h.itemId(), ""),
                        h.batchNo(),
                        places.getOrDefault(h.locationId(), ""),
                        h.type().name(),
                        h.qtyIn(),
                        h.qtyOut(),
                        h.balanceAfter(),
                        h.reason(),
                        names.getOrDefault(h.userId(), "")))
            .toList(),
        ledger.historyCount(f),
        Math.max(0, page),
        size);
  }

  @Transactional(readOnly = true)
  public List<StoreViews.Option> items(String q) {
    return catalog.searchItems(q, 20).stream()
        .map(i -> new StoreViews.Option(i.id(), i.code(), i.name(), i.type(), i.unit()))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<StoreViews.Option> suppliers() {
    return catalog.suppliers().stream()
        .map(
            s ->
                new StoreViews.Option(
                    s.id(), s.code(), s.name(), s.active() ? "ACTIVE" : "INACTIVE", ""))
        .toList();
  }
}
