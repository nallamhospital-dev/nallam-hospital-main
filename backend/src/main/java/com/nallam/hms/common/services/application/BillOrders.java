package com.nallam.hms.common.services.application;

import com.nallam.hms.common.bills.infrastructure.BillStore;
import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import com.nallam.hms.common.orders.api.OrderEnums.Source;
import com.nallam.hms.common.orders.api.OrderService;
import com.nallam.hms.common.orders.infrastructure.OrderStore;
import com.nallam.hms.common.services.domain.ServiceError;
import com.nallam.hms.common.services.domain.ServiceRules;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ties bill lines to order items (D-056): a hospital bill reuses the advised requests and makes the
 * rest; paying or crediting the bill releases them to the counter; cancelling it cancels them.
 * Every call joins the bill's transaction, so the bill and its items change together.
 */
@Service
public class BillOrders {

  /** One priced bill line as the order box needs it; {@code requestItems} are advised items. */
  public record Charged(
      int lineNo, long tariffId, String category, BigDecimal qty, List<Long> requestItems) {

    public Charged {
      requestItems = requestItems == null ? List.of() : List.copyOf(requestItems);
    }
  }

  /** Who asked for the work; the priority and the prescription are about its lab tests only. */
  public record Request(
      Source source, Long doctorId, Priority labPriority, Long prescriptionFileId) {}

  private static final List<ItemStatus> RELEASABLE = List.of(ItemStatus.BILLED);
  private static final List<ItemStatus> CANCELLABLE = List.of(ItemStatus.BILLED, ItemStatus.PAID);
  private static final List<ItemStatus> STARTED =
      List.of(ItemStatus.IN_PROGRESS, ItemStatus.COMPLETED);

  private final OrderService orders;
  private final OrderStore items;
  private final BillStore bills;

  BillOrders(OrderService orders, OrderStore items, BillStore bills) {
    this.orders = orders;
    this.items = items;
    this.bills = bills;
  }

  /**
   * Checks the advised requests a new bill wants to reuse, before anything is saved: each is still
   * REQUESTED, is this patient's, is the same price-list row, and fits the line's quantity.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void checkRequests(long patientId, List<Charged> lines) {
    Set<Long> seen = new HashSet<>();
    for (Charged c : lines) {
      if (c.requestItems().isEmpty()) {
        continue;
      }
      if (ServiceRules.kindFor(c.category()) == null) {
        throw new BusinessRuleException(ServiceError.BAD_LINE, c.lineNo(), "nothing to reuse");
      }
      if (c.requestItems().size() > c.qty().intValue()) {
        throw new BusinessRuleException(
            ServiceError.BAD_LINE, c.lineNo(), "more requests than the quantity");
      }
      for (Long id : c.requestItems()) {
        if (!seen.add(id)) {
          throw new ConflictException(ServiceError.REQUEST_GONE, c.lineNo());
        }
      }
      Map<Long, OrderStore.Held> held =
          items.lockItems(c.requestItems()).stream()
              .collect(Collectors.toMap(OrderStore.Held::id, Function.identity()));
      for (Long id : c.requestItems()) {
        OrderStore.Held h = held.get(id);
        if (h == null
            || h.status() != ItemStatus.REQUESTED
            || h.patientId() != patientId
            || h.tariffId() == null
            || h.tariffId() != c.tariffId()) {
          throw new ConflictException(ServiceError.REQUEST_GONE, c.lineNo());
        }
      }
    }
  }

  /** After the bill and its lines are saved: one order item per unit, each tied to its line. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void forNewBill(long billId, long patientId, Request request, List<Charged> lines) {
    for (Charged c : lines) {
      ItemKind kind = ServiceRules.kindFor(c.category());
      if (kind == null) {
        continue;
      }
      for (Long id : c.requestItems()) {
        orders.billed(id, billId, c.lineNo());
      }
      int fresh = c.qty().intValueExact() - c.requestItems().size();
      if (fresh <= 0) {
        continue;
      }
      OrderService.OrderView order =
          orders.create(
              new OrderService.NewOrder(
                  patientId,
                  request.source(),
                  null,
                  null,
                  request.doctorId(),
                  null,
                  kind == ItemKind.LAB ? request.labPriority() : Priority.ROUTINE,
                  kind == ItemKind.LAB ? request.prescriptionFileId() : null,
                  Collections.nCopies(
                      fresh,
                      new OrderService.NewItem(kind, c.tariffId(), null, BigDecimal.ONE, null))));
      order.items().forEach(i -> orders.billed(i.id(), billId, c.lineNo()));
    }
  }

  /** Paid in full, or the balance stands on approved or emergency credit: the counter may work. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void release(long billId) {
    move(billId, RELEASABLE, ItemStatus.PAID);
  }

  /** The owner approved the bill's cancellation: nothing on it may be done any more. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void cancel(long billId) {
    move(billId, CANCELLABLE, ItemStatus.CANCELLED);
  }

  /** D-056 Q2: a bill with work already done cannot be sent for cancellation. */
  @Transactional(propagation = Propagation.MANDATORY)
  public boolean anyStarted(long billId) {
    return !items.itemsOnBillLines(bills.lineIds(billId).values(), STARTED).isEmpty();
  }

  private void move(long billId, List<ItemStatus> from, ItemStatus to) {
    for (Long id : items.itemsOnBillLines(bills.lineIds(billId).values(), from)) {
      orders.markItemStatus(id, to);
    }
  }
}
