package com.nallam.hms.masters.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

/** The one price list (D-036), read-only for billing, OP, IP, Lab and Services. */
public interface TariffCatalog {

  /** One price-list row as a bill needs it. {@code group} is the printed section heading. */
  record TariffRef(
      long id,
      String code,
      String name,
      String category,
      String group,
      BigDecimal rate,
      boolean opAllowed,
      boolean ipAllowed,
      boolean active) {}

  List<TariffRef> byIds(Collection<Long> ids);

  /** Active OP-billable rows of these categories whose code or name contains {@code q}. */
  List<TariffRef> search(String q, Collection<String> categories, int limit);
}
