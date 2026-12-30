package com.nallam.hms.masters.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Items, suppliers and stock places, read-only for Store, Pharmacy, IP and Lab. */
public interface StockCatalog {

  /** {@code name} is the brand name with its strength, as stock screens show it. */
  record ItemRef(
      long id,
      String code,
      String name,
      String type,
      String category,
      String unit,
      BigDecimal gstPct,
      BigDecimal reorderLevel,
      BigDecimal minStockLevel,
      boolean active) {}

  record SupplierRef(long id, String code, String name, boolean active) {}

  record PlaceRef(long id, String code, String name, String type) {}

  /** Stock place codes the store uses by name (V202612121200). */
  String CENTRAL_STORE = "CENTRAL_STORE";

  String PHARMACY = "PHARMACY";

  List<ItemRef> items(Collection<Long> ids);

  /** Active non-lab items whose code, brand or generic name contains {@code q}. */
  List<ItemRef> searchItems(String q, int limit);

  /** As {@link #searchItems}, lab items too: the store receives them from suppliers. */
  List<ItemRef> searchReceivable(String q, int limit);

  /** Every active non-lab item, for stock screens that list the whole shelf. */
  List<ItemRef> stockItems();

  Optional<SupplierRef> supplier(long id);

  List<SupplierRef> suppliers();

  Optional<PlaceRef> place(String code);

  List<PlaceRef> places();

  /** The places this person works at (Settings → Stock Places → staff). */
  List<PlaceRef> placesOf(long userId);
}
