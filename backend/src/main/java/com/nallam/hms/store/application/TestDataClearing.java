package com.nallam.hms.store.application;

import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.store.domain.StoreError;
import com.nallam.hms.store.infrastructure.TestDataStore;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets a tester empty the stock and the Item List on staging and laptops (D-060). Items already
 * sold, prescribed, moved or counted are kept, so bills, payments and shifts stay correct.
 */
@Service
@ConditionalOnProperty(name = "hms.deployment.environment", havingValue = "STAGING")
public class TestDataClearing {

  public record Kept(String name, String reason) {}

  /** {@code items}, {@code batches} and {@code receipts} are what can go (or went). */
  public record Summary(int items, int batches, int receipts, List<Kept> kept) {}

  private final TestDataStore store;
  private final AuditTrail audit;

  TestDataClearing(TestDataStore store, AuditTrail audit) {
    this.store = store;
    this.audit = audit;
  }

  @Transactional(readOnly = true)
  public Summary preview() {
    Map<Long, String> items = store.items();
    Map<Long, String> used = store.used();
    return summary(items, used, free(items, used));
  }

  @Transactional
  public Summary clear(boolean itemsToo) {
    Map<Long, String> items = store.lockItems();
    Map<Long, String> used = store.used();
    List<Long> free = free(items, used);
    Summary done = summary(items, used, free);
    if (free.isEmpty()) {
      return done;
    }
    try {
      store.deleteStock(free);
      if (itemsToo) {
        store.deleteItems(free);
      }
    } catch (DataIntegrityViolationException e) {
      throw new BusinessRuleException(StoreError.CHANGED);
    }
    audit.record(
        "TEST_STOCK_CLEARED",
        "STOCK",
        "staging",
        Map.of(
            "itemsDeleted", itemsToo ? done.items() : 0,
            "batches", done.batches(),
            "receipts", done.receipts(),
            "itemsKept", done.kept().size()));
    return done;
  }

  private static List<Long> free(Map<Long, String> items, Map<Long, String> used) {
    return items.keySet().stream().filter(id -> !used.containsKey(id)).toList();
  }

  private Summary summary(Map<Long, String> items, Map<Long, String> used, List<Long> free) {
    List<Kept> kept =
        items.entrySet().stream()
            .filter(e -> used.containsKey(e.getKey()))
            .map(e -> new Kept(e.getValue(), used.get(e.getKey())))
            .toList();
    return new Summary(free.size(), store.countBatches(free), store.countReceipts(free), kept);
  }
}
