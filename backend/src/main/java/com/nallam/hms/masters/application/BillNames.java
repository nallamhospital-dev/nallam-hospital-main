package com.nallam.hms.masters.application;

import com.nallam.hms.masters.domain.ItemMatcher;
import com.nallam.hms.masters.domain.MasterError;
import com.nallam.hms.masters.infrastructure.CatalogStore;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Matches the names on a supplier's bill to our items, and remembers what the store chose. */
@Service
public class BillNames {

  public record Wanted(String name, String code) {}

  public record Found(long id, String code, String name, String type, String unit) {}

  /** {@code how} and {@code item} are null when a person has to choose. */
  public record Answer(ItemMatcher.How how, Found item, List<Found> suggestions) {}

  public record Chosen(String name, long itemId) {}

  private final CatalogStore store;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  BillNames(CatalogStore store, AuditTrail audit, CurrentUser currentUser, Clock clock) {
    this.store = store;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<Answer> match(long supplierId, List<Wanted> names) {
    Map<Long, CatalogStore.Item> items =
        store.activeStockItems().stream()
            .collect(Collectors.toMap(CatalogStore.Item::id, Function.identity()));
    ItemMatcher matcher =
        new ItemMatcher(
            items.values().stream()
                .map(
                    i ->
                        new ItemMatcher.Known(
                            i.id(), i.code(), i.barcode(), i.brandName(), i.strength(), i.form()))
                .toList(),
            store.supplierItemNames(supplierId));
    return names.stream()
        .map(n -> matcher.match(n.name(), n.code()))
        .map(
            m ->
                new Answer(
                    m.how(),
                    m.itemId() == null ? null : found(items.get(m.itemId())),
                    m.suggestions().stream().map(id -> found(items.get(id))).toList()))
        .toList();
  }

  @Transactional
  public void remember(long supplierId, List<Chosen> chosen) {
    if (store.supplier(supplierId).isEmpty()) {
      throw new NotFoundException(MasterError.NOT_FOUND);
    }
    Map<String, Long> byKey = new LinkedHashMap<>();
    chosen.forEach(c -> byKey.put(ItemMatcher.nameKey(c.name()), c.itemId()));
    byKey.remove("");
    long known =
        store.itemsByIds(byKey.values()).stream().filter(i -> !"LAB".equals(i.itemType())).count();
    if (known != byKey.values().stream().distinct().count()) {
      throw new NotFoundException(MasterError.NOT_FOUND);
    }
    store.rememberItemNames(supplierId, byKey, LocalDateTime.now(clock), currentUser.id());
    audit.record(
        "SUPPLIER_NAMES_SAVED", "SUPPLIER", Long.toString(supplierId), Map.of("items", byKey));
  }

  private static Found found(CatalogStore.Item i) {
    String name = i.strength() == null ? i.brandName() : i.brandName() + " " + i.strength();
    return new Found(i.id(), i.code(), name, i.itemType(), i.unit());
  }
}
