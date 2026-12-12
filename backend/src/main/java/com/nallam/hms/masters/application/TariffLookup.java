package com.nallam.hms.masters.application;

import com.nallam.hms.masters.api.TariffCatalog;
import com.nallam.hms.masters.infrastructure.TariffStore;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link TariffCatalog} over the masters' own store. */
@Service
class TariffLookup implements TariffCatalog {

  /** Printed section headings per category, as the templates group a bill. */
  private static final Map<String, String> GROUPS =
      Map.of(
          "INVESTIGATION", "Investigations",
          "LAB", "Laboratory",
          "PROCEDURE", "Procedures",
          "NURSING_SERVICE", "Nursing services",
          "OT", "Operation theatre",
          "CONSULTATION", "Consultation",
          "BED", "Bed charges",
          "NURSING", "Nursing charges",
          "OTHER", "Other services");

  private final TariffStore store;

  TariffLookup(TariffStore store) {
    this.store = store;
  }

  @Override
  @Transactional(readOnly = true)
  public List<TariffRef> byIds(Collection<Long> ids) {
    return store.byIds(ids).stream().map(TariffLookup::ref).toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<TariffRef> search(String q, Collection<String> categories, int limit) {
    return store.searchBillable(q, categories, Math.clamp(limit, 1, 50)).stream()
        .map(TariffLookup::ref)
        .toList();
  }

  private static TariffRef ref(TariffStore.Row r) {
    return new TariffRef(
        r.id(),
        r.code(),
        r.name(),
        r.category(),
        GROUPS.getOrDefault(r.category(), "Other services"),
        r.rate(),
        r.opAllowed(),
        r.ipAllowed(),
        r.active());
  }
}
