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
import com.nallam.hms.common.services.infrastructure.ServiceQueries;
import com.nallam.hms.common.services.infrastructure.ServiceQueries.Row;
import com.nallam.hms.masters.api.DoctorCatalog;
import com.nallam.hms.masters.api.TariffCatalog;
import com.nallam.hms.masters.api.TariffCatalog.TariffRef;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Service Counter (K08 §1, D-056): doctor-advised requests, the worklist with its access
 * labels, marking a service done, and the requested → billed → paid → done reconciliation.
 */
@Service
public class ServiceCounter {

  public record RequestLine(long tariffId, int qty) {}

  public record NewRequest(long patientId, Long doctorId, List<RequestLine> lines) {}

  /** A doctor who may be named as advising a request (K20 C-8: always from the doctor master). */
  public record AdvisingDoctor(long id, String name, String department) {}

  public record Created(long orderId, String orderNo, int items) {}

  /** One unit of a service or test, as the counter and New Bill show it. */
  public record Item(
      long id,
      String kind,
      String status,
      Long tariffId,
      String code,
      String name,
      String category,
      BigDecimal rate,
      long patientId,
      String patientUhid,
      String patientName,
      String patientGender,
      String patientAge,
      String doctor,
      String orderNo,
      LocalDateTime orderedAt,
      String orderedBy,
      Long billId,
      String billNo,
      String access,
      String accessTone,
      boolean ready,
      LocalDateTime completedAt,
      String completedBy,
      String notes) {}

  public record ReconRow(
      String category,
      long requested,
      long notBilled,
      long billed,
      long cleared,
      long completed,
      long pending,
      BigDecimal value) {}

  public record Reconciliation(
      LocalDate from, LocalDate to, List<ReconRow> rows, List<Item> unbilled) {}

  private static final int MAX_REQUEST_LINES = 20;
  private static final int MAX_REASON = 200;
  private static final long MAX_DAYS = 92;
  private static final Set<String> TELL_ROLES = Set.of("RECEPTION", "BILLING");
  private static final Logger log = LoggerFactory.getLogger(ServiceCounter.class);

  private final ServiceQueries queries;
  private final OrderService orders;
  private final OrderStore items;
  private final BillStore bills;
  private final TariffCatalog tariff;
  private final DoctorCatalog doctors;
  private final PatientDirectory patients;
  private final UserNames userNames;
  private final CurrentUser currentUser;
  private final AuditTrail audit;
  private final NotificationService notifications;
  private final Clock clock;

  ServiceCounter(
      ServiceQueries queries,
      OrderService orders,
      OrderStore items,
      BillStore bills,
      TariffCatalog tariff,
      DoctorCatalog doctors,
      PatientDirectory patients,
      UserNames userNames,
      CurrentUser currentUser,
      AuditTrail audit,
      NotificationService notifications,
      Clock clock) {
    this.queries = queries;
    this.orders = orders;
    this.items = items;
    this.bills = bills;
    this.tariff = tariff;
    this.doctors = doctors;
    this.patients = patients;
    this.userNames = userNames;
    this.currentUser = currentUser;
    this.audit = audit;
    this.notifications = notifications;
    this.clock = clock;
  }

  /** Active doctors for the Doctor field of a request, by name. */
  @Transactional(readOnly = true)
  public List<AdvisingDoctor> advisingDoctors() {
    return doctors.doctors().stream()
        .filter(DoctorCatalog.DoctorRef::active)
        .map(d -> new AdvisingDoctor(d.id(), d.name(), d.departmentName()))
        .sorted(java.util.Comparator.comparing(AdvisingDoctor::name))
        .toList();
  }

  /** The price-list rows a request may name: counter services and lab tests. */
  @Transactional(readOnly = true)
  public List<TariffRef> requestable(String q) {
    Set<String> categories = new HashSet<>(ServiceRules.COUNTER_CATEGORIES);
    categories.add("LAB");
    return tariff.search(q, categories, 30);
  }

  /** K08: advice recorded as REQUESTED (not billed); Reception and Billing are told. */
  @Transactional
  public Created request(NewRequest in) {
    PatientRef patient =
        patients
            .byId(in.patientId())
            .orElseThrow(() -> new BusinessRuleException(ServiceError.UNKNOWN_PATIENT));
    if (in.lines() == null || in.lines().isEmpty()) {
      throw new BusinessRuleException(ServiceError.NO_LINES);
    }
    if (in.lines().size() > MAX_REQUEST_LINES) {
      throw new BusinessRuleException(ServiceError.BAD_LINE, MAX_REQUEST_LINES + 1, "too many");
    }
    if (in.doctorId() != null && doctors.doctor(in.doctorId()).isEmpty()) {
      throw new BusinessRuleException(ServiceError.BAD_LINE, 0, "no such doctor");
    }
    Map<Long, TariffRef> refs =
        tariff.byIds(in.lines().stream().map(RequestLine::tariffId).toList()).stream()
            .collect(Collectors.toMap(TariffRef::id, Function.identity()));
    List<OrderService.NewItem> units = new ArrayList<>();
    int no = 1;
    for (RequestLine l : in.lines()) {
      TariffRef t = refs.get(l.tariffId());
      ItemKind kind = t == null ? null : ServiceRules.kindFor(t.category());
      if (t == null || !t.active() || kind == null) {
        throw new BusinessRuleException(ServiceError.BAD_LINE, no, "not a service or test");
      }
      if (l.qty() < 1 || l.qty() > ServiceRules.MAX_UNITS) {
        throw new BusinessRuleException(
            ServiceError.BAD_LINE, no, "the quantity must be 1 to " + ServiceRules.MAX_UNITS);
      }
      units.addAll(
          Collections.nCopies(
              l.qty(), new OrderService.NewItem(kind, t.id(), null, BigDecimal.ONE, null)));
      no++;
    }
    OrderService.OrderView order =
        orders.create(
            new OrderService.NewOrder(
                patient.id(),
                Source.WALK_IN,
                null,
                null,
                in.doctorId(),
                null,
                Priority.ROUTINE,
                null,
                units));
    notifications.send(
        new Notice(
            "SERVICE_REQUESTED",
            Notice.Severity.INFO,
            "Bill needed",
            order.orderNo() + ": " + units.size() + " advised service(s) waiting for a bill",
            TELL_ROLES,
            null,
            "ORDER",
            Long.toString(order.id()),
            currentUser.id()));
    log.info("Services requested orderId={} items={}", order.id(), units.size());
    return new Created(order.id(), order.orderNo(), units.size());
  }

  @Transactional
  public Item withdraw(long itemId, String reasonText) {
    String reason = ServiceRules.tidy(reasonText, MAX_REASON);
    if (reason == null) {
      throw new BusinessRuleException(ServiceError.WITHDRAW_REASON);
    }
    OrderStore.Held held =
        items.lockItems(List.of(itemId)).stream().findFirst().orElseThrow(NotFoundException::new);
    if (held.status() != ItemStatus.REQUESTED || held.kind() == ItemKind.DRUG) {
      throw new ConflictException(ServiceError.NOT_WITHDRAWABLE);
    }
    orders.markItemStatus(itemId, ItemStatus.CANCELLED);
    items.setWithdrawReason(itemId, reason);
    audit.record(
        "SERVICE_REQUEST_WITHDRAWN",
        "ORDER",
        Long.toString(held.orderId()),
        Map.of("itemId", itemId, "reason", reason));
    return describe(List.of(queries.one(itemId).orElseThrow())).getFirst();
  }

  /**
   * K08: only a released item is done, by the counter, with notes. The bill row is locked first so
   * a cancellation request and a "done" cannot pass each other.
   */
  @Transactional
  public Item complete(long itemId, String notesText) {
    Row before = queries.one(itemId).orElseThrow(NotFoundException::new);
    if (before.kind() != ItemKind.SERVICE) {
      throw new ConflictException(ServiceError.NOT_A_SERVICE);
    }
    if (before.billId() != null) {
      bills.lock(before.billId());
    }
    items.lockItems(List.of(itemId));
    Row now = queries.one(itemId).orElseThrow(NotFoundException::new);
    ServiceRules.Access access =
        ServiceRules.access(now.status(), now.billStatus(), now.creditStatus());
    if (!access.ok()) {
      throw new ConflictException(ServiceError.NOT_READY, access.label());
    }
    orders.markItemStatus(itemId, ItemStatus.COMPLETED);
    String notes = ServiceRules.tidy(notesText, ServiceRules.MAX_NOTES);
    if (notes != null) {
      items.setDoneNotes(itemId, notes);
    }
    audit.record(
        "SERVICE_DONE",
        "ORDER",
        Long.toString(now.orderId()),
        Map.of("itemId", itemId, "billNo", now.billNo() == null ? "" : now.billNo()));
    log.info("Service done orderId={} itemId={}", now.orderId(), itemId);
    return describe(List.of(queries.one(itemId).orElseThrow())).getFirst();
  }

  /** Everything the counter needs today: to do, waiting, not billed, and done today. */
  @Transactional(readOnly = true)
  public List<Item> worklist() {
    return describe(queries.worklist(LocalDate.now(clock).atStartOfDay()));
  }

  @Transactional(readOnly = true)
  public List<Item> advised(long patientId) {
    return describe(queries.advised(patientId));
  }

  @Transactional(readOnly = true)
  public Reconciliation reconciliation(LocalDate from, LocalDate to) {
    if (from == null
        || to == null
        || to.isBefore(from)
        || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
      throw new BusinessRuleException(ServiceError.BAD_RANGE);
    }
    List<Row> rows = queries.ordered(from, to);
    Map<Long, TariffRef> refs = tariffOf(rows);
    Map<String, long[]> counts = new LinkedHashMap<>();
    Map<String, BigDecimal> value = new HashMap<>();
    List<Row> unbilled = new ArrayList<>();
    for (Row r : rows) {
      if (r.status() == ItemStatus.CANCELLED) {
        continue;
      }
      TariffRef t = refs.get(r.tariffId());
      String category = t == null ? "OTHER" : t.category();
      long[] c = counts.computeIfAbsent(category, k -> new long[6]);
      c[0]++;
      switch (r.status()) {
        case REQUESTED -> {
          c[1]++;
          unbilled.add(r);
        }
        case BILLED -> c[2]++;
        case PAID, IN_PROGRESS -> {
          c[2]++;
          c[3]++;
          c[5]++;
        }
        case COMPLETED -> {
          c[2]++;
          c[3]++;
          c[4]++;
        }
        default -> {}
      }
      if (r.status() != ItemStatus.REQUESTED && r.rate() != null) {
        value.merge(category, r.rate(), BigDecimal::add);
      }
    }
    List<ReconRow> out =
        counts.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(
                e ->
                    new ReconRow(
                        e.getKey(),
                        e.getValue()[0],
                        e.getValue()[1],
                        e.getValue()[2],
                        e.getValue()[3],
                        e.getValue()[4],
                        e.getValue()[5],
                        value.getOrDefault(e.getKey(), BigDecimal.ZERO)))
            .toList();
    return new Reconciliation(from, to, out, describe(unbilled));
  }

  private List<Item> describe(List<Row> rows) {
    if (rows.isEmpty()) {
      return List.of();
    }
    Map<Long, TariffRef> refs = tariffOf(rows);
    Map<Long, Optional<PatientRef>> people = new HashMap<>();
    rows.forEach(r -> people.computeIfAbsent(r.patientId(), patients::byId));
    Map<Long, String> names =
        userNames.of(
            rows.stream()
                .flatMap(r -> Stream.of(r.orderedBy(), r.completedBy()))
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList());
    Map<Long, String> doctorNames = new HashMap<>();
    rows.stream()
        .map(Row::doctorId)
        .filter(java.util.Objects::nonNull)
        .distinct()
        .forEach(id -> doctors.doctor(id).ifPresent(d -> doctorNames.put(id, d.name())));
    return rows.stream()
        .map(
            r -> {
              TariffRef t = refs.get(r.tariffId());
              PatientRef p = people.get(r.patientId()).orElse(null);
              ServiceRules.Access a =
                  ServiceRules.access(r.status(), r.billStatus(), r.creditStatus());
              return new Item(
                  r.itemId(),
                  r.kind().name(),
                  r.status().name(),
                  r.tariffId(),
                  t == null ? "" : t.code(),
                  t == null ? "" : t.name(),
                  t == null ? "" : t.category(),
                  r.rate() != null ? r.rate() : t == null ? null : t.rate(),
                  r.patientId(),
                  p == null ? "" : p.uhid(),
                  p == null ? "" : p.fullName(),
                  p == null ? "" : p.gender(),
                  p == null ? null : p.ageText(),
                  r.doctorId() == null ? null : doctorNames.get(r.doctorId()),
                  r.orderNo(),
                  r.orderedAt(),
                  names.getOrDefault(r.orderedBy(), ""),
                  r.billId(),
                  r.billNo(),
                  a.label(),
                  a.tone(),
                  a.ok(),
                  r.completedAt(),
                  r.completedBy() == null ? null : names.getOrDefault(r.completedBy(), ""),
                  r.doneNotes() != null ? r.doneNotes() : r.withdrawReason());
            })
        .toList();
  }

  private Map<Long, TariffRef> tariffOf(List<Row> rows) {
    List<Long> ids =
        rows.stream().map(Row::tariffId).filter(java.util.Objects::nonNull).distinct().toList();
    return ids.isEmpty()
        ? Map.of()
        : tariff.byIds(ids).stream().collect(Collectors.toMap(TariffRef::id, Function.identity()));
  }
}
