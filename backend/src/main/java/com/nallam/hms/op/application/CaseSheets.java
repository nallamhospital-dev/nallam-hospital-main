package com.nallam.hms.op.application;

import com.nallam.hms.common.bills.api.BillKind;
import com.nallam.hms.common.bills.api.BillService;
import com.nallam.hms.common.lab.api.LabVisits;
import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import com.nallam.hms.common.orders.api.OrderEnums.Source;
import com.nallam.hms.common.orders.api.OrderService;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.masters.api.TariffCatalog;
import com.nallam.hms.masters.api.TariffCatalog.TariffRef;
import com.nallam.hms.op.domain.OpError;
import com.nallam.hms.op.domain.OpRules;
import com.nallam.hms.op.infrastructure.VisitStore;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The case sheet (K05 §6): notes, prescription and advised tests. Completing it locks it; the
 * prescription goes to the pharmacy and the tests to Billing (an unpaid services bill) through the
 * common orders box.
 */
@Service
public class CaseSheets {

  public record RxInput(
      long itemId,
      String dose,
      String frequency,
      Integer days,
      String instructions,
      BigDecimal qty) {}

  public record SheetInput(
      String complaints,
      String history,
      String examination,
      String diagnosis,
      String advice,
      LocalDate followUpDate,
      List<RxInput> prescription,
      List<Long> tests) {}

  private static final Pattern FREQUENCY =
      Pattern.compile("^[0-9½]{1,2}(-[0-9½]{1,2}){1,3}$|^(SOS|STAT|OD|BD|TDS|QID|HS)$");

  private final VisitStore store;
  private final OpVisits visits;
  private final StockCatalog stock;
  private final TariffCatalog tariff;
  private final OrderService orders;
  private final BillService bills;
  private final LabVisits labVisits;
  private final NotificationService notifications;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  CaseSheets(
      VisitStore store,
      OpVisits visits,
      StockCatalog stock,
      TariffCatalog tariff,
      OrderService orders,
      BillService bills,
      LabVisits labVisits,
      NotificationService notifications,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.visits = visits;
    this.stock = stock;
    this.tariff = tariff;
    this.orders = orders;
    this.bills = bills;
    this.labVisits = labVisits;
    this.notifications = notifications;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public OpViews.Detail detail(long visitId) {
    OpViews.Visit v = visits.view(visitId);
    return new OpViews.Detail(v, sheet(visitId), visits.history(v.patientId(), visitId));
  }

  @Transactional
  public OpViews.Detail save(long visitId, long doctorId, SheetInput in) {
    VisitStore.Visit v = visits.mine(visitId, doctorId);
    writable(v);
    write(v, in);
    audit.record("OP_CASE_SHEET_SAVED", "OP_VISIT", Long.toString(visitId), Map.of());
    return detail(visitId);
  }

  @Transactional
  public OpViews.Detail complete(long visitId, long doctorId, SheetInput in) {
    finish(visitId, doctorId, in, null);
    return detail(visitId);
  }

  /** Completes the sheet and asks the front office to admit the patient (K05 §6). */
  @Transactional
  public OpViews.Detail adviseAdmission(long visitId, long doctorId, SheetInput in, String reason) {
    String why = OpVisits.tidy(reason, 200);
    if (why == null) {
      throw new BusinessRuleException(OpError.REASON);
    }
    finish(visitId, doctorId, in, why);
    return detail(visitId);
  }

  private void finish(long visitId, long doctorId, SheetInput in, String admitReason) {
    VisitStore.Visit v = visits.mine(visitId, doctorId);
    if (!"IN_CONSULTATION".equals(v.status())) {
      throw new ConflictException(OpError.STATE, OpVisits.label(v.status()));
    }
    writable(v);
    write(v, in);
    if (OpVisits.tidy(in.diagnosis(), 1000) == null) {
      throw new BusinessRuleException(OpError.DIAGNOSIS);
    }
    Source source = v.emergency() ? Source.EMERGENCY : Source.OP;
    List<VisitStore.RxLine> rx = store.prescription(visitId);
    Long drugOrder = null;
    if (!rx.isEmpty()) {
      drugOrder =
          orders
              .create(
                  new OrderService.NewOrder(
                      v.patientId(),
                      source,
                      visitId,
                      null,
                      doctorId,
                      null,
                      Priority.ROUTINE,
                      null,
                      rx.stream()
                          .map(
                              l ->
                                  new OrderService.NewItem(
                                      ItemKind.DRUG, null, l.itemId(), l.qty(), dosage(l)))
                          .toList()))
              .id();
    }
    List<VisitStore.TestLine> tests = store.tests(visitId);
    Long testOrder = null;
    Long testBill = null;
    if (!tests.isEmpty()) {
      Map<Long, TariffRef> refs =
          tariff.byIds(tests.stream().map(VisitStore.TestLine::tariffId).toList()).stream()
              .collect(Collectors.toMap(TariffRef::id, Function.identity()));
      BillService.BillRef bill =
          bills.create(
              new BillService.NewBill(
                  BillKind.SERVICES,
                  v.patientId(),
                  doctorId,
                  tests.stream()
                      .map(
                          t -> {
                            TariffRef r = refs.get(t.tariffId());
                            return new BillService.Line(
                                r.id(), r.code(), r.name(), r.group(), BigDecimal.ONE, r.rate());
                          })
                      .toList(),
                  List.of()));
      testBill = bill.id();
      OrderService.OrderView order =
          orders.create(
              new OrderService.NewOrder(
                  v.patientId(),
                  source,
                  visitId,
                  null,
                  doctorId,
                  null,
                  v.emergency() ? Priority.STAT : Priority.ROUTINE,
                  null,
                  tests.stream()
                      .map(
                          t ->
                              new OrderService.NewItem(
                                  "LAB".equals(refs.get(t.tariffId()).category())
                                      ? ItemKind.LAB
                                      : ItemKind.SERVICE,
                                  t.tariffId(),
                                  null,
                                  BigDecimal.ONE,
                                  null))
                      .toList()));
      long billId = bill.id();
      order.items().forEach(i -> orders.billed(i.id(), billId, i.lineNo()));
      labVisits.open(
          billId,
          v.patientId(),
          LabVisits.CameBy.DOCTOR,
          doctorId,
          new LabVisits.Request(
              v.emergency() ? Priority.STAT : Priority.ROUTINE, null, null, null, null));
      testOrder = order.id();
    }
    store.lockSheet(visitId, drugOrder, testOrder, testBill);
    LocalDateTime now = LocalDateTime.now(clock);
    VisitStore.Visit fresh = store.lock(visitId).orElseThrow();
    boolean ok =
        admitReason == null
            ? store.setStatus(fresh, "COMPLETED", null, now)
            : store.referIp(fresh, admitReason, now);
    if (!ok) {
      throw new ConflictException(OpError.CHANGED);
    }
    audit.record(
        admitReason == null ? "OP_COMPLETED" : "OP_ADMISSION_ADVISED",
        "OP_VISIT",
        Long.toString(visitId),
        Map.of("medicines", rx.size(), "tests", tests.size()));
    if (admitReason != null) {
      notifications.send(
          Notice.toRoles(
                  "OP_ADMISSION_ADVISED",
                  Notice.Severity.WARNING,
                  "Admission advised · token " + v.token(),
                  "The doctor advised admission. Open the visit to admit the patient.",
                  Set.of("RECEPTION", "SUPER_ADMIN"))
              .about("OP_VISIT", Long.toString(visitId))
              .by(currentUser.id()));
    }
    if (!tests.isEmpty()) {
      notifications.send(
          Notice.toRoles(
                  "OP_TESTS_BILLED",
                  Notice.Severity.INFO,
                  "Tests to collect · token " + v.token(),
                  tests.size() + " advised test(s) wait for payment at the Billing Desk.",
                  Set.of("BILLING", "RECEPTION"))
              .about("OP_VISIT", Long.toString(visitId))
              .by(currentUser.id()));
    }
  }

  private void write(VisitStore.Visit v, SheetInput in) {
    if (in.followUpDate() != null && in.followUpDate().isBefore(LocalDate.now(clock))) {
      throw new BusinessRuleException(OpError.FOLLOW_UP);
    }
    store.saveSheet(
        new VisitStore.Sheet(
            v.id(),
            OpVisits.tidy(in.complaints(), 2000),
            OpVisits.tidy(in.history(), 2000),
            OpVisits.tidy(in.examination(), 2000),
            OpVisits.tidy(in.diagnosis(), 1000),
            OpVisits.tidy(in.advice(), 2000),
            in.followUpDate(),
            false,
            null,
            null,
            null,
            LocalDateTime.now(clock),
            0),
        currentUser.id());
    store.replacePrescription(v.id(), prescription(in.prescription()));
    store.replaceTests(v.id(), tests(in.tests()));
  }

  private List<VisitStore.RxLine> prescription(List<RxInput> in) {
    if (in == null || in.isEmpty()) {
      return List.of();
    }
    if (in.size() > 40) {
      throw new BusinessRuleException(OpError.PRESCRIPTION, 41, "at most 40 medicines");
    }
    Map<Long, StockCatalog.ItemRef> items =
        stock.items(in.stream().map(RxInput::itemId).toList()).stream()
            .collect(Collectors.toMap(StockCatalog.ItemRef::id, Function.identity()));
    List<VisitStore.RxLine> out = new ArrayList<>();
    int no = 1;
    for (RxInput r : in) {
      StockCatalog.ItemRef item = items.get(r.itemId());
      if (item == null || !item.active()) {
        throw new BusinessRuleException(
            OpError.PRESCRIPTION, no, "choose a medicine from the list");
      }
      String dose = OpVisits.tidy(r.dose(), 40);
      if (dose == null) {
        throw new BusinessRuleException(OpError.PRESCRIPTION, no, "write the dose, e.g. 1 tab");
      }
      String freq = OpVisits.tidy(r.frequency(), 20);
      if (freq == null || !FREQUENCY.matcher(freq.toUpperCase(java.util.Locale.ROOT)).matches()) {
        throw new BusinessRuleException(
            OpError.PRESCRIPTION, no, "write how often, e.g. 1-0-1 or SOS");
      }
      int days = r.days() == null ? 0 : r.days();
      if (days < 1 || days > 365) {
        throw new BusinessRuleException(OpError.PRESCRIPTION, no, "days must be 1 to 365");
      }
      BigDecimal qty =
          r.qty() != null && r.qty().signum() > 0 ? r.qty() : OpRules.quantity(freq, days);
      if (qty.stripTrailingZeros().scale() > 0 || qty.compareTo(BigDecimal.valueOf(9999)) > 0) {
        throw new BusinessRuleException(
            OpError.PRESCRIPTION, no, "quantity must be a whole number");
      }
      out.add(
          new VisitStore.RxLine(
              no,
              item.id(),
              item.name(),
              dose,
              freq,
              days,
              OpVisits.tidy(r.instructions(), 100),
              qty));
      no++;
    }
    return out;
  }

  private List<VisitStore.TestLine> tests(List<Long> ids) {
    if (ids == null || ids.isEmpty()) {
      return List.of();
    }
    if (ids.size() > 40) {
      throw new BusinessRuleException(OpError.INVESTIGATION, 41, "at most 40 tests");
    }
    Map<Long, TariffRef> refs =
        tariff.byIds(ids).stream().collect(Collectors.toMap(TariffRef::id, Function.identity()));
    List<VisitStore.TestLine> out = new ArrayList<>();
    int no = 1;
    for (Long id : ids.stream().distinct().toList()) {
      TariffRef t = refs.get(id);
      if (t == null
          || !t.active()
          || !t.opAllowed()
          || !OpVisits.TEST_CATEGORIES.contains(t.category())) {
        throw new BusinessRuleException(OpError.INVESTIGATION, no, "choose a test from the list");
      }
      out.add(new VisitStore.TestLine(no, t.id(), t.name()));
      no++;
    }
    return out;
  }

  private void writable(VisitStore.Visit v) {
    if (store.sheet(v.id()).map(VisitStore.Sheet::locked).orElse(false)) {
      throw new ConflictException(OpError.LOCKED);
    }
    if (!List.of("WAITING", "VITALS_DONE", "IN_CONSULTATION").contains(v.status())) {
      throw new ConflictException(OpError.STATE, OpVisits.label(v.status()));
    }
  }

  private OpViews.CaseSheet sheet(long visitId) {
    var s = store.sheet(visitId);
    String billNo =
        s.map(VisitStore.Sheet::testBillId)
            .flatMap(id -> bills.byIds(List.of(id)).stream().findFirst())
            .map(BillService.BillRef::billNo)
            .orElse(null);
    return new OpViews.CaseSheet(
        s.map(VisitStore.Sheet::complaints).orElse(null),
        s.map(VisitStore.Sheet::history).orElse(null),
        s.map(VisitStore.Sheet::examination).orElse(null),
        s.map(VisitStore.Sheet::diagnosis).orElse(null),
        s.map(VisitStore.Sheet::advice).orElse(null),
        s.map(VisitStore.Sheet::followUpDate).orElse(null),
        s.map(VisitStore.Sheet::locked).orElse(false),
        store.prescription(visitId).stream()
            .map(
                l ->
                    new OpViews.RxLine(
                        l.lineNo(),
                        l.itemId(),
                        l.itemName(),
                        l.dose(),
                        l.frequency(),
                        l.days(),
                        l.instructions(),
                        l.qty()))
            .toList(),
        store.tests(visitId).stream()
            .map(t -> new OpViews.TestLine(t.lineNo(), t.tariffId(), t.name()))
            .toList(),
        billNo);
  }

  /** How the pharmacy label reads the line: "1 tab · 1-0-1 · 5 days · after food". */
  static String dosage(VisitStore.RxLine l) {
    String s =
        l.dose() + " · " + l.frequency() + " · " + l.days() + (l.days() == 1 ? " day" : " days");
    return l.instructions() == null ? s : s + " · " + l.instructions();
  }

  @Transactional(readOnly = true)
  public List<OpViews.Option> searchMedicines(String q) {
    return stock.searchItems(q, 20).stream()
        .filter(StockCatalog.ItemRef::active)
        .map(i -> new OpViews.Option(i.id(), i.code(), i.name(), i.unit()))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<OpViews.Option> searchTests(String q) {
    return tariff.search(q, OpVisits.TEST_CATEGORIES, 20).stream()
        .filter(TariffRef::opAllowed)
        .map(
            t ->
                new OpViews.Option(
                    t.id(), t.code(), t.name(), t.group() + " · ₹" + t.rate().toPlainString()))
        .toList();
  }
}
