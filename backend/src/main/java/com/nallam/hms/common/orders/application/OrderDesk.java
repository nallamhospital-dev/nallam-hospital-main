package com.nallam.hms.common.orders.application;

import com.nallam.hms.common.bills.infrastructure.BillStore;
import com.nallam.hms.common.orders.api.OrderCreated;
import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import com.nallam.hms.common.orders.api.OrderEnums.OrderStatus;
import com.nallam.hms.common.orders.api.OrderService;
import com.nallam.hms.common.orders.domain.OrderError;
import com.nallam.hms.common.orders.domain.OrderRules;
import com.nallam.hms.common.orders.infrastructure.OrderStore;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link OrderService}: the shared order book (ER §3). */
@Service
class OrderDesk implements OrderService {

  private static final Logger log = LoggerFactory.getLogger(OrderDesk.class);

  private final OrderStore store;
  private final BillStore bills;
  private final PatientDirectory patients;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  OrderDesk(
      OrderStore store,
      BillStore bills,
      PatientDirectory patients,
      NumberService numbers,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      ApplicationEventPublisher events,
      Clock clock) {
    this.store = store;
    this.bills = bills;
    this.patients = patients;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.events = events;
    this.clock = clock;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public OrderView create(NewOrder order) {
    OrderRules.check(order);
    if (patients.byId(order.patientId()).isEmpty()) {
      throw new BusinessRuleException(OrderError.UNKNOWN_PATIENT);
    }
    LocalDate day = businessDate.today();
    String orderNo = numbers.next(NumberKey.LAB_ORDER, day);
    long id = store.insert(orderNo, order, LocalDateTime.now(clock), currentUser.id(), day);
    Set<ItemKind> kinds = EnumSet.noneOf(ItemKind.class);
    order.items().forEach(i -> kinds.add(i.kind()));
    audit.record(
        "ORDER_CREATED",
        "ORDER",
        Long.toString(id),
        Map.of("orderNo", orderNo, "lines", order.items().size(), "source", order.source().name()));
    events.publishEvent(new OrderCreated(id, orderNo, order.patientId(), Set.copyOf(kinds)));
    log.info("Order created orderId={} lines={}", id, order.items().size());
    return store.find(id).orElseThrow();
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<OrderView> get(long orderId) {
    return store.find(orderId);
  }

  @Override
  @Transactional(readOnly = true)
  public List<OrderView> findOpen(ItemKind kind, long patientId) {
    return store.openWith(kind, patientId).stream()
        .map(id -> store.find(id).orElseThrow())
        .toList();
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public OrderView markItemStatus(long itemId, ItemStatus to) {
    OrderStore.Line line = store.lockLine(itemId).orElseThrow(NotFoundException::new);
    if (!line.status().canMoveTo(to)) {
      throw new ConflictException(OrderError.INVALID_STATE, line.status().name(), to.name());
    }
    if (!store.moveLine(line, to, LocalDateTime.now(clock), currentUser.id())) {
      throw new ConflictException(OrderError.CHANGED);
    }
    OrderStatus status = OrderRules.statusOf(store.lineStatuses(line.orderId()));
    store.setStatus(line.orderId(), status);
    audit.record(
        "ORDER_ITEM_UPDATED",
        "ORDER",
        Long.toString(line.orderId()),
        Map.of("itemId", itemId, "from", line.status().name(), "to", to.name()));
    log.info("Order line moved orderId={} itemId={} to={}", line.orderId(), itemId, to);
    return store.find(line.orderId()).orElseThrow();
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public OrderView billed(long itemId, long billId, int billLineNo) {
    Long lineId = bills.lineIds(billId).get(billLineNo);
    if (lineId == null) {
      throw new NotFoundException();
    }
    OrderView order = markItemStatus(itemId, ItemStatus.BILLED);
    store.linkToBillLine(itemId, lineId);
    return order;
  }
}
