package com.nallam.hms.store.application;

import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.masters.api.StockCatalog.ItemRef;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock Insights (K09 §9): what the store holds in money, what moves, what sits and what expires.
 */
@Service
public class StockInsights {

  public record Value(String key, BigDecimal value, long batches) {}

  public record Mover(
      long itemId, String name, String unit, BigDecimal out30, BigDecimal inStore) {}

  public record Insights(
      BigDecimal stockValue,
      List<Value> byType,
      BigDecimal expiringValue,
      BigDecimal expiredValue,
      List<Mover> fastMoving,
      List<Mover> notMoving) {}

  private final StockLedger ledger;
  private final StockCatalog catalog;
  private final BusinessDateService businessDate;

  StockInsights(StockLedger ledger, StockCatalog catalog, BusinessDateService businessDate) {
    this.ledger = ledger;
    this.catalog = catalog;
    this.businessDate = businessDate;
  }

  /** Values use the purchase rate of each batch; batches without a rate count as zero. */
  @Transactional(readOnly = true)
  public Insights store() {
    long place = catalog.place(StockCatalog.CENTRAL_STORE).orElseThrow().id();
    LocalDate today = businessDate.today();
    List<StockLedger.Balance> batches = ledger.balancesAt(place);
    Map<Long, BigDecimal> out30 = ledger.outflow(place, today.minusDays(30), today);
    Set<Long> shown = new HashSet<>(out30.keySet());
    batches.forEach(b -> shown.add(b.itemId()));
    Map<Long, ItemRef> items =
        catalog.items(shown).stream().collect(Collectors.toMap(ItemRef::id, Function.identity()));
    Map<String, BigDecimal> byType = new HashMap<>();
    Map<String, Long> countByType = new HashMap<>();
    Map<Long, BigDecimal> qtyByItem = new HashMap<>();
    BigDecimal total = BigDecimal.ZERO;
    BigDecimal expiring = BigDecimal.ZERO;
    BigDecimal expired = BigDecimal.ZERO;
    for (StockLedger.Balance b : batches) {
      BigDecimal v =
          b.qty().multiply(b.purchaseRate() == null ? BigDecimal.ZERO : b.purchaseRate());
      String type = items.containsKey(b.itemId()) ? items.get(b.itemId()).type() : "OTHER";
      byType.merge(type, v, BigDecimal::add);
      countByType.merge(type, 1L, Long::sum);
      qtyByItem.merge(b.itemId(), b.qty(), BigDecimal::add);
      total = total.add(v);
      if (b.expiryDate() != null && !b.expiryDate().isAfter(today)) {
        expired = expired.add(v);
      } else if (b.expiryDate() != null && !b.expiryDate().isAfter(today.plusDays(90))) {
        expiring = expiring.add(v);
      }
    }
    Map<Long, BigDecimal> out90 = ledger.outflow(place, today.minusDays(90), today);
    List<Mover> fast =
        out30.entrySet().stream()
            .sorted(Map.Entry.<Long, BigDecimal>comparingByValue().reversed())
            .limit(10)
            .map(e -> mover(items, e.getKey(), e.getValue(), qtyByItem))
            .toList();
    List<Mover> idle =
        qtyByItem.keySet().stream()
            .filter(id -> !out90.containsKey(id))
            .map(id -> mover(items, id, BigDecimal.ZERO, qtyByItem))
            .sorted(Comparator.comparing(Mover::inStore).reversed())
            .limit(10)
            .toList();
    return new Insights(
        scale(total),
        byType.entrySet().stream()
            .map(e -> new Value(e.getKey(), scale(e.getValue()), countByType.get(e.getKey())))
            .sorted(Comparator.comparing(Value::key))
            .toList(),
        scale(expiring),
        scale(expired),
        fast,
        idle);
  }

  private static Mover mover(
      Map<Long, ItemRef> items, long id, BigDecimal out, Map<Long, BigDecimal> qty) {
    ItemRef i = items.get(id);
    return new Mover(
        id,
        i == null ? "" : i.name(),
        i == null ? "" : i.unit(),
        out,
        qty.getOrDefault(id, BigDecimal.ZERO));
  }

  private static BigDecimal scale(BigDecimal v) {
    return v.setScale(2, RoundingMode.HALF_UP);
  }
}
