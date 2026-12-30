package com.nallam.hms.masters.application;

import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.masters.domain.ItemName;
import com.nallam.hms.masters.infrastructure.CatalogStore;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link StockCatalog} over the masters' own store. */
@Service
class StockLookup implements StockCatalog {

  private final CatalogStore store;
  private final com.nallam.hms.masters.infrastructure.PlaceStaffStore staff;

  StockLookup(CatalogStore store, com.nallam.hms.masters.infrastructure.PlaceStaffStore staff) {
    this.store = store;
    this.staff = staff;
  }

  @Override
  @Transactional(readOnly = true)
  public List<PlaceRef> placesOf(long userId) {
    List<Long> ids = staff.placesOf(userId);
    return places().stream().filter(p -> ids.contains(p.id())).toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<ItemRef> items(Collection<Long> ids) {
    return store.itemsByIds(ids).stream().map(StockLookup::ref).toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<ItemRef> searchItems(String q, int limit) {
    return store.searchStockItems(q, Math.clamp(limit, 1, 50), false).stream()
        .map(StockLookup::ref)
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<ItemRef> searchReceivable(String q, int limit) {
    return store.searchStockItems(q, Math.clamp(limit, 1, 50), true).stream()
        .map(StockLookup::ref)
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<ItemRef> stockItems() {
    return store.searchStockItems(null, 5000, false).stream().map(StockLookup::ref).toList();
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<SupplierRef> supplier(long id) {
    return store.supplier(id).map(StockLookup::ref);
  }

  @Override
  @Transactional(readOnly = true)
  public List<SupplierRef> suppliers() {
    return store.suppliers().stream().map(StockLookup::ref).toList();
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<PlaceRef> place(String code) {
    return places().stream().filter(p -> p.code().equals(code)).findFirst();
  }

  @Override
  @Transactional(readOnly = true)
  public List<PlaceRef> places() {
    return store.locations().stream()
        .map(l -> new PlaceRef(l.id(), l.code(), l.name(), l.type()))
        .toList();
  }

  private static ItemRef ref(CatalogStore.Item i) {
    return new ItemRef(
        i.id(),
        i.code(),
        ItemName.of(i.brandName(), i.strength()),
        i.itemType(),
        i.category(),
        i.unit(),
        i.gstPct(),
        i.reorderLevel(),
        i.minStockLevel(),
        i.active());
  }

  private static SupplierRef ref(CatalogStore.Supplier s) {
    return new SupplierRef(s.id(), s.code(), s.name(), "ACTIVE".equals(s.status()));
  }
}
