package com.nallam.hms.common.orders.domain;

import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import com.nallam.hms.common.orders.api.OrderEnums.OrderStatus;
import com.nallam.hms.common.orders.api.OrderService.NewItem;
import com.nallam.hms.common.orders.api.OrderService.NewOrder;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

/** Shape rules of an order (ER §3) and how its status follows its lines. Pure, so table-tested. */
public final class OrderRules {

  static final int MAX_LINES = 100;
  static final BigDecimal MAX_QTY = new BigDecimal("10000");

  private OrderRules() {}

  public static void check(NewOrder o) {
    if (o.source() == null || o.priority() == null) {
      throw new BusinessRuleException(OrderError.BAD_ORDER, "source and priority");
    }
    List<NewItem> items = o.items();
    if (items == null || items.isEmpty()) {
      throw new BusinessRuleException(OrderError.NO_LINES);
    }
    if (items.size() > MAX_LINES) {
      throw new BusinessRuleException(OrderError.TOO_MANY_LINES);
    }
    for (int i = 0; i < items.size(); i++) {
      check(i + 1, items.get(i));
    }
  }

  static void check(int line, NewItem it) {
    if (it == null || it.kind() == null) {
      throw new BusinessRuleException(OrderError.BAD_LINE, line, "say what it is");
    }
    boolean drug = it.kind() == ItemKind.DRUG;
    // A medicine is a stock item; a test or service is a price-list row. Never both.
    if (drug && (it.itemId() == null || it.tariffId() != null)) {
      throw new BusinessRuleException(OrderError.BAD_LINE, line, "a medicine needs an item");
    }
    if (!drug && (it.tariffId() == null || it.itemId() != null)) {
      throw new BusinessRuleException(
          OrderError.BAD_LINE, line, "a test or service needs a price-list entry");
    }
    if (it.qty() == null
        || it.qty().signum() <= 0
        || it.qty().compareTo(MAX_QTY) > 0
        || it.qty().stripTrailingZeros().scale() > 2) {
      throw new BusinessRuleException(
          OrderError.BAD_LINE, line, "the quantity must be more than 0");
    }
    if (it.dosage() != null && it.dosage().length() > 60) {
      throw new BusinessRuleException(OrderError.BAD_LINE, line, "the dosage is too long");
    }
  }

  /** OPEN while any line waits; CANCELLED when every line was cancelled; else COMPLETED. */
  public static OrderStatus statusOf(Collection<ItemStatus> lines) {
    if (lines.stream().anyMatch(s -> !s.isFinished())) {
      return OrderStatus.OPEN;
    }
    return lines.stream().allMatch(s -> s == ItemStatus.CANCELLED)
        ? OrderStatus.CANCELLED
        : OrderStatus.COMPLETED;
  }
}
