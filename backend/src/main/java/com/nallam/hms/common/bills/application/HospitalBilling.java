package com.nallam.hms.common.bills.application;

import com.nallam.hms.common.approvals.api.ApprovalDecided;
import com.nallam.hms.common.approvals.api.ApprovalService;
import com.nallam.hms.common.approvals.api.ApprovalType;
import com.nallam.hms.common.bills.api.BillKind;
import com.nallam.hms.common.bills.domain.BillError;
import com.nallam.hms.common.bills.domain.BillRules;
import com.nallam.hms.common.bills.domain.BillStatus;
import com.nallam.hms.common.bills.infrastructure.BillStore;
import com.nallam.hms.common.bills.infrastructure.BillStore.Header;
import com.nallam.hms.common.lab.api.LabVisits;
import com.nallam.hms.common.lab.api.LabVisits.CameBy;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import com.nallam.hms.common.orders.api.OrderEnums.Source;
import com.nallam.hms.common.payments.api.PaymentKind;
import com.nallam.hms.common.payments.api.PaymentService;
import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.common.payments.api.PaymentSource;
import com.nallam.hms.common.payments.domain.PaymentRules;
import com.nallam.hms.common.payments.infrastructure.PaymentStore;
import com.nallam.hms.common.services.application.BillOrders;
import com.nallam.hms.common.services.domain.ServiceRules;
import com.nallam.hms.masters.api.DoctorCatalog;
import com.nallam.hms.masters.api.LabTestCatalog;
import com.nallam.hms.masters.api.TariffCatalog;
import com.nallam.hms.masters.api.TariffCatalog.TariffRef;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The hospital bill (K07 §3, §5): services and tests from the price list, paid now or later at the
 * counter; cancellations wait for the owner's yes (Approvals). Only IP bills take a discount
 * (D-050), so this bill refuses one. The bill, its lines, its payment and its audit lines are
 * written in one transaction.
 */
@Service
public class HospitalBilling {

  private static final int PATIENT_ROWS = 20;

  /** Price-list categories a hospital bill may carry; consultation and bed rows bill elsewhere. */
  public static final Set<String> BILLABLE =
      Set.of("INVESTIGATION", "LAB", "PROCEDURE", "NURSING_SERVICE", "OTHER");

  private static final String LAB = "LAB";
  static final String REF_TYPE = "BILL";
  private static final int MAX_TEXT = 200;
  private static final Logger log = LoggerFactory.getLogger(HospitalBilling.class);

  /** {@code requestItems}: doctor-advised order items this line bills (D-056), may be empty. */
  public record NewLine(long tariffId, BigDecimal qty, List<Long> requestItems) {

    public NewLine {
      requestItems = requestItems == null ? List.of() : List.copyOf(requestItems);
    }

    public NewLine(long tariffId, BigDecimal qty) {
      this(tariffId, qty, List.of());
    }
  }

  /** {@code discount} stays in the request for older screens; anything but zero is refused. */
  public record NewBill(
      long patientId,
      String requestedBy,
      Long doctorId,
      String outsideDoctor,
      List<NewLine> lines,
      BigDecimal discount,
      String discountReason,
      List<Part> payment,
      LabVisits.Request lab) {}

  private final BillStore store;
  private final PaymentStore paymentRows;
  private final PaymentService payments;
  private final ApprovalService approvals;
  private final TariffCatalog tariff;
  private final PatientDirectory patients;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final NotificationService notifications;
  private final BillOrders billOrders;
  private final LabVisits labVisits;
  private final LabTestCatalog labTests;
  private final DoctorCatalog doctors;
  private final Clock clock;

  HospitalBilling(
      BillStore store,
      PaymentStore paymentRows,
      PaymentService payments,
      ApprovalService approvals,
      TariffCatalog tariff,
      PatientDirectory patients,
      NumberService numbers,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      NotificationService notifications,
      BillOrders billOrders,
      LabVisits labVisits,
      LabTestCatalog labTests,
      DoctorCatalog doctors,
      Clock clock) {
    this.store = store;
    this.paymentRows = paymentRows;
    this.payments = payments;
    this.approvals = approvals;
    this.tariff = tariff;
    this.patients = patients;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.notifications = notifications;
    this.billOrders = billOrders;
    this.labVisits = labVisits;
    this.labTests = labTests;
    this.doctors = doctors;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<BillViews.TariffOption> searchTariff(String q) {
    return tariff.search(q, BILLABLE, 30).stream()
        .map(t -> new BillViews.TariffOption(t.id(), t.code(), t.name(), t.group(), t.rate()))
        .toList();
  }

  /** Which of these price-list rows are lab tests, and what to ask for them (07-lab.md §6). */
  @Transactional(readOnly = true)
  public List<BillViews.LabTest> labTests(List<Long> tariffIds) {
    return labTests.byTariffIds(tariffIds).stream()
        .map(
            t ->
                new BillViews.LabTest(
                    t.tariffId(),
                    t.sampleType(),
                    t.tatHours(),
                    t.rxRequired(),
                    t.consentRequired(),
                    t.pregnancyRange()))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<BillViews.DoctorOption> doctors() {
    return doctors.doctors().stream()
        .filter(DoctorCatalog.DoctorRef::active)
        .map(d -> new BillViews.DoctorOption(d.id(), d.name(), d.departmentName()))
        .toList();
  }

  @Transactional
  public BillViews.Bill create(NewBill in) {
    if (in.discount() != null && in.discount().signum() != 0) {
      throw new BusinessRuleException(BillError.NO_DISCOUNT);
    }
    PatientRef patient =
        patients
            .byId(in.patientId())
            .orElseThrow(() -> new BusinessRuleException(BillError.UNKNOWN_PATIENT));
    CameBy cameBy = cameBy(in.requestedBy());
    String requestedBy = cameBy == CameBy.SELF ? "PATIENT" : cameBy.name();
    String outside = tidy(in.outsideDoctor());
    if (cameBy == CameBy.OUTSIDE && outside == null) {
      throw new BusinessRuleException(BillError.OUTSIDE_DOCTOR);
    }
    Long doctorId = cameBy == CameBy.DOCTOR ? activeDoctor(in.doctorId()) : null;
    List<BillOrders.Charged> charged = new ArrayList<>();
    List<BillStore.Line> lines = lines(in.lines(), charged);
    billOrders.checkRequests(patient.id(), charged);
    List<Long> labIds =
        charged.stream()
            .filter(c -> LAB.equals(c.category()))
            .map(BillOrders.Charged::tariffId)
            .toList();
    if (!labIds.isEmpty()) {
      labVisits.check(patient.id(), cameBy, in.lab(), labIds);
    }
    BillRules.Totals t =
        BillRules.totals(lines.stream().map(BillStore.Line::amount).toList(), BigDecimal.ZERO);
    boolean paysNow = in.payment() != null && !in.payment().isEmpty();
    LocalDate day = businessDate.today();
    boolean onlyLab = labIds.size() == charged.size();
    String billNo = numbers.next(onlyLab ? NumberKey.LAB_BILL : NumberKey.OPD_BILL, day);
    long id =
        store.insert(
            new BillStore.NewHeader(
                billNo,
                BillKind.HOSPITAL,
                patient.id(),
                patient.uhid(),
                patient.fullName(),
                patient.gender(),
                patient.ageText(),
                patient.mobile(),
                requestedBy,
                cameBy == CameBy.OUTSIDE ? outside : null,
                t.gross(),
                t.discount(),
                null,
                t.net(),
                t.roundOff(),
                t.payable(),
                BillStatus.UNPAID,
                LocalDateTime.now(clock),
                currentUser.id(),
                day),
            lines);
    if (doctorId != null) {
      store.setDoctor(id, doctorId);
    }
    audit.record(
        "BILL_CREATED",
        "BILL",
        Long.toString(id),
        Map.of(
            "billNo", billNo,
            "lines", lines.size(),
            "gross", t.gross().toPlainString(),
            "payable", t.payable().toPlainString()));
    billOrders.forNewBill(
        id,
        patient.id(),
        new BillOrders.Request(
            cameBy == CameBy.OUTSIDE ? Source.OUTSIDE_RX : Source.WALK_IN,
            doctorId,
            in.lab() == null || in.lab().priority() == null
                ? Priority.ROUTINE
                : in.lab().priority(),
            in.lab() == null ? null : in.lab().prescriptionFileId()),
        charged);
    if (!labIds.isEmpty()) {
      labVisits.open(id, patient.id(), cameBy, doctorId, in.lab());
    }
    if (paysNow) {
      collectInto(store.lock(id).orElseThrow(), in.payment());
    }
    log.info("Bill created billId={} lines={}", id, lines.size());
    return view(id);
  }

  @Transactional
  public BillViews.Bill collect(long billId, List<Part> parts) {
    Header h = store.lock(billId).orElseThrow(NotFoundException::new);
    collectInto(h, parts);
    return view(billId);
  }

  @Transactional
  public BillViews.Bill requestCancel(long billId, int version, String reasonText) {
    String reason = tidy(reasonText);
    if (reason == null) {
      throw new BusinessRuleException(BillError.CANCEL_REASON);
    }
    Header h = store.lock(billId).orElseThrow(NotFoundException::new);
    if (!h.status().canMoveTo(BillStatus.CANCEL_PENDING)) {
      throw new ConflictException(BillError.NOT_CANCELLABLE, label(h.status()));
    }
    if (billOrders.anyStarted(billId)) {
      throw new ConflictException(BillError.SERVICE_DONE);
    }
    if (labVisits.hasResults(billId)) {
      throw new ConflictException(BillError.LAB_RESULTED);
    }
    if (h.version() != version || !store.startCancel(h, reason)) {
      throw new ConflictException(BillError.CHANGED);
    }
    audit.record(
        "BILL_CANCEL_REQUESTED",
        "BILL",
        Long.toString(billId),
        Map.of("billNo", h.billNo(), "paid", h.paid().toPlainString()));
    ApprovalService.Requested r =
        approvals.request(
            new ApprovalService.NewRequest(
                ApprovalType.HOSPITAL_BILL_CANCEL,
                REF_TYPE,
                billId,
                h.billNo(),
                h.patientId(),
                h.paid().signum() > 0 ? h.paid() : h.payable(),
                null,
                reason,
                Map.of(
                    "Bill amount", h.payable().toPlainString(),
                    "Paid so far", h.paid().toPlainString())));
    store.setApproval(billId, r.requestId());
    return view(billId);
  }

  /**
   * The approved refund, paid at the counter in the cashier's shift. The parts must add up to what
   * was paid; the screen offers them in the modes the patient paid (K07 §4).
   */
  @Transactional
  public BillViews.Bill payRefund(long billId, List<Part> parts) {
    Header h = store.lock(billId).orElseThrow(NotFoundException::new);
    if (h.status() != BillStatus.REFUND_DUE) {
      throw new ConflictException(BillError.NO_REFUND_DUE);
    }
    BigDecimal due = h.paid().subtract(h.refunded());
    BigDecimal total = PaymentRules.total(PaymentRules.clean(parts));
    if (total.compareTo(due) != 0) {
      throw new BusinessRuleException(BillError.REFUND_AMOUNT, due.toPlainString());
    }
    for (Part p : parts) {
      payments.refund(purpose(h, PaymentKind.REFUND), p);
    }
    if (!store.update(h, BillStatus.CANCELLED, h.paid(), h.paid())) {
      throw new ConflictException(BillError.CHANGED);
    }
    audit.record(
        "BILL_REFUNDED",
        "BILL",
        Long.toString(billId),
        Map.of("billNo", h.billNo(), "amount", due.toPlainString()));
    log.info("Bill refunded billId={}", billId);
    return view(billId);
  }

  /**
   * The owner's answer; runs inside the decision's transaction, so both commit together. Discount
   * answers still arrive for bills saved before D-050 that were waiting on one.
   */
  @EventListener
  public void onDecision(ApprovalDecided d) {
    if (REF_TYPE.equals(d.refType()) && d.type() == ApprovalType.CREDIT) {
      if (store.decideCredit(d.refId(), d.approved() ? "APPROVED" : "REJECTED")) {
        if (d.approved()) {
          billOrders.release(d.refId());
        }
        audit.record(
            d.approved() ? "BILL_CREDIT_APPROVED" : "BILL_CREDIT_REJECTED",
            "BILL",
            Long.toString(d.refId()),
            Map.of("approvalId", d.requestId()));
      }
      return;
    }
    if (!REF_TYPE.equals(d.refType())
        || d.type() != ApprovalType.HOSPITAL_DISCOUNT
            && d.type() != ApprovalType.HOSPITAL_BILL_CANCEL) {
      return;
    }
    Header h = store.lock(d.refId()).orElse(null);
    if (h == null || h.approvalId() != null && h.approvalId() != d.requestId()) {
      return;
    }
    if (d.type() == ApprovalType.HOSPITAL_DISCOUNT) {
      onDiscount(h, d.approved());
    } else {
      onCancel(h, d.approved());
    }
  }

  private void onDiscount(Header h, boolean approved) {
    if (h.status() != BillStatus.DISCOUNT_PENDING) {
      return;
    }
    boolean done;
    if (approved) {
      done = store.update(h, BillStatus.UNPAID, h.paid(), h.refunded());
    } else {
      BillRules.Totals t = BillRules.totals(List.of(h.gross()), BigDecimal.ZERO);
      done = store.dropDiscount(h, t.net(), t.roundOff(), t.payable());
    }
    if (!done) {
      throw new ConflictException(BillError.CHANGED);
    }
    audit.record(
        approved ? "BILL_DISCOUNT_APPROVED" : "BILL_DISCOUNT_REJECTED",
        "BILL",
        Long.toString(h.id()),
        Map.of("billNo", h.billNo(), "discount", h.discount().toPlainString()));
  }

  private void onCancel(Header h, boolean approved) {
    if (h.status() != BillStatus.CANCEL_PENDING) {
      return;
    }
    BillStatus to =
        !approved
            ? h.statusBefore()
            : h.paid().signum() > 0 ? BillStatus.REFUND_DUE : BillStatus.CANCELLED;
    if (!store.update(h, to, h.paid(), h.refunded())) {
      throw new ConflictException(BillError.CHANGED);
    }
    if (approved) {
      billOrders.cancel(h.id());
      labVisits.cancel(h.id());
    }
    audit.record(
        approved ? "BILL_CANCEL_APPROVED" : "BILL_CANCEL_REJECTED",
        "BILL",
        Long.toString(h.id()),
        Map.of("billNo", h.billNo(), "status", to.name()));
  }

  /**
   * K07 §3: the unpaid balance stands as CREDIT (the owner approves, Approvals) or EMERGENCY (the
   * owner is told at once). The money is still collected later from the bill.
   */
  @Transactional
  public BillViews.Bill markCredit(long billId, String type, String reasonText) {
    String reason = tidy(reasonText);
    if (reason == null || !"CREDIT".equals(type) && !"EMERGENCY".equals(type)) {
      throw new BusinessRuleException(BillError.CREDIT);
    }
    Header h = store.lock(billId).orElseThrow(NotFoundException::new);
    if (!h.status().takesPayment() || h.payable().compareTo(h.paid()) <= 0) {
      throw new ConflictException(BillError.CREDIT_STATE);
    }
    boolean emergency = "EMERGENCY".equals(type);
    if (!store.markCredit(billId, type, reason, emergency ? "EMERGENCY" : "PENDING")) {
      throw new ConflictException(BillError.CREDIT_STATE);
    }
    BigDecimal due = h.payable().subtract(h.paid());
    audit.record(
        emergency ? "BILL_EMERGENCY_CREDIT" : "BILL_CREDIT_REQUESTED",
        "BILL",
        Long.toString(billId),
        Map.of("billNo", h.billNo(), "due", due.toPlainString()));
    if (emergency) {
      billOrders.release(billId);
      labVisits.makeStat(billId);
      notifications.send(
          new Notice(
              "BILL_EMERGENCY",
              Notice.Severity.WARNING,
              "Emergency credit",
              h.billNo() + " left unpaid as emergency (Rs " + due.toPlainString() + "): " + reason,
              Set.of("SUPER_ADMIN"),
              null,
              "BILL",
              Long.toString(billId),
              currentUser.id()));
    } else {
      ApprovalService.Requested r =
          approvals.request(
              new ApprovalService.NewRequest(
                  ApprovalType.CREDIT,
                  REF_TYPE,
                  billId,
                  h.billNo(),
                  h.patientId(),
                  due,
                  null,
                  reason,
                  Map.of("Patient", h.patientName(), "Bill amount", h.payable().toPlainString())));
      store.setCreditApproval(billId, r.requestId());
    }
    return view(billId);
  }

  /** The Billing Desk (K07 §7): every bill with something left to do, oldest first. */
  @Transactional(readOnly = true)
  public List<BillViews.Row> desk() {
    return rows(store.open());
  }

  private List<BillViews.Row> rows(List<Header> rows) {
    Map<Long, String> names =
        rows.isEmpty()
            ? Map.of()
            : userNames.of(rows.stream().map(Header::createdBy).distinct().toList());
    return rows.stream()
        .map(
            h ->
                new BillViews.Row(
                    h.id(),
                    h.billNo(),
                    h.kind(),
                    h.patientUhid(),
                    h.patientName(),
                    h.patientMobile(),
                    h.payable(),
                    h.paid(),
                    balance(h),
                    h.status(),
                    h.createdAt(),
                    names.getOrDefault(h.createdBy(), "")))
        .toList();
  }

  @Transactional(readOnly = true)
  public BillViews.Bill view(long billId) {
    Header h = store.find(billId).orElseThrow(NotFoundException::new);
    BillStore.Credit credit = store.credit(billId);
    List<PaymentStore.Line> rows = paymentRows.forBill(billId);
    Map<Long, String> names =
        userNames.of(
            Stream.concat(Stream.of(h.createdBy()), rows.stream().map(PaymentStore.Line::userId))
                .distinct()
                .toList());
    return new BillViews.Bill(
        h.id(),
        h.billNo(),
        h.kind(),
        new BillViews.Patient(
            h.patientId(),
            h.patientUhid(),
            h.patientName(),
            h.patientGender(),
            h.patientAge(),
            h.patientMobile()),
        h.requestedBy(),
        doctorName(billId),
        h.outsideDoctor(),
        store.lines(billId).stream()
            .map(
                l ->
                    new BillViews.Line(
                        l.lineNo(),
                        l.code(),
                        l.name(),
                        l.groupName(),
                        l.qty(),
                        l.rate(),
                        l.amount()))
            .toList(),
        h.gross(),
        h.discount(),
        h.discountReason(),
        h.net(),
        h.roundOff(),
        h.payable(),
        h.paid(),
        h.refunded(),
        balance(h),
        h.status(),
        h.cancelReason(),
        credit.type(),
        credit.reason(),
        credit.status(),
        rows.stream()
            .map(
                p ->
                    new BillViews.Payment(
                        p.receiptNo(),
                        p.kind().name(),
                        p.mode().name(),
                        p.amount(),
                        p.tendered(),
                        p.changeGiven(),
                        p.reference(),
                        p.paidAt(),
                        names.getOrDefault(p.userId(), "")))
            .toList(),
        labVisits.ofBill(billId).orElse(null),
        h.createdAt(),
        names.getOrDefault(h.createdBy(), ""),
        h.businessDate(),
        h.version());
  }

  @Transactional(readOnly = true)
  public BillViews.Bill viewByNo(String billNo) {
    return view(store.findByNo(billNo).orElseThrow(NotFoundException::new).id());
  }

  /** The patient's latest hospital bills and what all of them come to (patient profile). */
  @Transactional(readOnly = true)
  public BillViews.PatientBills ofPatient(long patientId) {
    BillStore.Totals t = store.patientTotals(patientId);
    return new BillViews.PatientBills(
        t.bills(), t.billed(), t.balance(), rows(store.ofPatient(patientId, PATIENT_ROWS)));
  }

  @Transactional(readOnly = true)
  public BillViews.Page register(
      LocalDate from, LocalDate to, String q, BillStatus status, int page) {
    int size = 50;
    int safePage = Math.max(0, page);
    String needle = tidy(q);
    BillStore.Filter f =
        new BillStore.Filter(
            from,
            to,
            needle == null ? null : needle.replace("\\", "").replace("%", "").replace("_", ""),
            status);
    List<Header> rows = store.register(f, safePage, size);
    return new BillViews.Page(rows(rows), store.count(f), safePage, size);
  }

  private void collectInto(Header h, List<Part> parts) {
    if (!h.status().takesPayment()) {
      throw new ConflictException(BillError.NOT_PAYABLE, label(h.status()));
    }
    BigDecimal due = h.payable().subtract(h.paid());
    BigDecimal total = PaymentRules.total(PaymentRules.clean(parts));
    if (total.compareTo(due) > 0) {
      throw new BusinessRuleException(BillError.TOO_MUCH, due.toPlainString());
    }
    PaymentService.Receipt receipt = payments.collect(purpose(h, PaymentKind.PAYMENT), parts);
    BigDecimal paid = h.paid().add(total);
    BillStatus to = BillRules.statusAfterPayment(paid, h.payable());
    if (!store.update(h, to, paid, h.refunded())) {
      throw new ConflictException(BillError.CHANGED);
    }
    if (to == BillStatus.PAID) {
      billOrders.release(h.id());
    }
    audit.record(
        "BILL_PAID",
        "BILL",
        Long.toString(h.id()),
        Map.of(
            "billNo", h.billNo(),
            "receiptNo", receipt.receiptNo(),
            "amount", total.toPlainString()));
  }

  private PaymentService.Purpose purpose(Header h, PaymentKind kind) {
    PaymentSource source = h.kind() == BillKind.HOSPITAL ? PaymentSource.HB : PaymentSource.OP;
    return new PaymentService.Purpose(kind, source, h.patientId(), h.id(), null, REF_TYPE, h.id());
  }

  private List<BillStore.Line> lines(List<NewLine> in, List<BillOrders.Charged> charged) {
    BillRules.checkLineCount(in == null ? 0 : in.size());
    Set<Long> ids = new HashSet<>();
    in.forEach(l -> ids.add(l.tariffId()));
    Map<Long, TariffRef> refs =
        tariff.byIds(ids).stream().collect(Collectors.toMap(TariffRef::id, Function.identity()));
    List<BillStore.Line> out = new ArrayList<>();
    int no = 1;
    for (NewLine l : in) {
      TariffRef t = refs.get(l.tariffId());
      if (t != null && !t.active()) {
        throw new BusinessRuleException(
            BillError.BAD_LINE, no, t.name() + " has been stopped; remove it from the bill");
      }
      if (t == null || !t.opAllowed() || !BILLABLE.contains(t.category())) {
        throw new BusinessRuleException(
            BillError.BAD_LINE, no, "this service cannot be billed here");
      }
      BillRules.checkQty(no, l.qty());
      if (!ServiceRules.wholeUnits(l.qty())) {
        throw new BusinessRuleException(
            BillError.BAD_LINE, no, "a test or service is counted in whole units");
      }
      charged.add(new BillOrders.Charged(no, t.id(), t.category(), l.qty(), l.requestItems()));
      out.add(
          new BillStore.Line(
              no++,
              t.id(),
              t.code(),
              t.name(),
              t.group(),
              l.qty(),
              t.rate(),
              BillRules.amount(l.qty(), t.rate())));
    }
    return out;
  }

  private static CameBy cameBy(String requestedBy) {
    return "OUTSIDE".equals(requestedBy)
        ? CameBy.OUTSIDE
        : "DOCTOR".equals(requestedBy) ? CameBy.DOCTOR : CameBy.SELF;
  }

  private Long activeDoctor(Long id) {
    if (id == null || doctors.doctor(id).filter(DoctorCatalog.DoctorRef::active).isEmpty()) {
      throw new BusinessRuleException(BillError.DOCTOR);
    }
    return id;
  }

  private String doctorName(long billId) {
    Long id = store.doctorId(billId);
    return id == null ? null : doctors.doctor(id).map(DoctorCatalog.DoctorRef::name).orElse(null);
  }

  private static BigDecimal balance(Header h) {
    return h.status() == BillStatus.CANCELLED || h.status() == BillStatus.REFUND_DUE
        ? BigDecimal.ZERO
        : h.payable().subtract(h.paid());
  }

  private static String label(BillStatus s) {
    return s.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
  }

  private static String tidy(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    String t = text.strip().replaceAll("\\s+", " ");
    return t.length() > MAX_TEXT ? t.substring(0, MAX_TEXT) : t;
  }
}
