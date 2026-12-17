package com.nallam.hms.common.orders.api;

import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import com.nallam.hms.common.orders.api.OrderEnums.OrderStatus;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import com.nallam.hms.common.orders.api.OrderEnums.Source;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Orders for medicines (DRUG, an item), tests (LAB) and services (SERVICE, a price-list row). The
 * caller checks its own permission; every call joins the caller's transaction.
 */
public interface OrderService {

  record NewItem(ItemKind kind, Long tariffId, Long itemId, BigDecimal qty, String dosage) {}

  record NewOrder(
      long patientId,
      Source source,
      Long opVisitId,
      Long admissionId,
      Long doctorId,
      Long referralDoctorId,
      Priority priority,
      Long rxFileId,
      List<NewItem> items) {}

  record ItemView(
      long id,
      int lineNo,
      ItemKind kind,
      Long tariffId,
      Long itemId,
      BigDecimal qty,
      String dosage,
      ItemStatus status,
      LocalDateTime completedAt,
      Long completedBy) {}

  record OrderView(
      long id,
      String orderNo,
      long patientId,
      Source source,
      Long opVisitId,
      Long admissionId,
      Long doctorId,
      Long referralDoctorId,
      Priority priority,
      Long rxFileId,
      LocalDateTime orderedAt,
      long orderedBy,
      OrderStatus status,
      List<ItemView> items) {}

  /** Numbers it ORD-NNNNN, audits it and publishes {@link OrderCreated}. */
  OrderView create(NewOrder order);

  Optional<OrderView> get(long orderId);

  /** The patient's open orders that still have a line of this kind waiting, oldest first. */
  List<OrderView> findOpen(ItemKind kind, long patientId);

  /** Moves one line along its states (K18); the order completes when every line is finished. */
  OrderView markItemStatus(long itemId, ItemStatus to);

  /**
   * Moves a REQUESTED line to BILLED and ties it to the bill line that charges it, so paying or
   * cancelling that bill moves the line too (D-056).
   */
  OrderView billed(long itemId, long billId, int billLineNo);
}
