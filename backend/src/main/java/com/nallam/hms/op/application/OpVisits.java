package com.nallam.hms.op.application;

import com.nallam.hms.common.bills.api.BillKind;
import com.nallam.hms.common.bills.api.BillService;
import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.masters.api.DoctorCatalog;
import com.nallam.hms.masters.api.DoctorCatalog.DoctorRef;
import com.nallam.hms.op.domain.OpError;
import com.nallam.hms.op.domain.OpRules;
import com.nallam.hms.op.infrastructure.VisitStore;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The OP visit (K05 §2–§5, §7–§9): reception creates it with the fee and a token, the nurse adds
 * vitals, the doctor calls, skips or completes it. Only a paid (or free) visit joins the queue.
 */
@Service
public class OpVisits {

  private static final int PATIENT_ROWS = 20;
  static final String FREE_HOURS = "op.freeReturnHours";
  static final String EMERGENCY_FEE = "op.emergencyFee";
  static final String SKIP_PLACES = "op.skipPlaces";
  static final String MAX_SKIPS = "op.maxSkips";
  private static final DateTimeFormatter HOURS = DateTimeFormatter.ofPattern("HH:mm");
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Logger log = LoggerFactory.getLogger(OpVisits.class);

  private final VisitStore store;
  private final PatientDirectory patients;
  private final DoctorCatalog doctors;
  private final BillService bills;
  private final SettingsReader settings;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  OpVisits(
      VisitStore store,
      PatientDirectory patients,
      DoctorCatalog doctors,
      BillService bills,
      SettingsReader settings,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.patients = patients;
    this.doctors = doctors;
    this.bills = bills;
    this.settings = settings;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  // ---- Reception ------------------------------------------------------------------------------

  @Transactional(readOnly = true)
  public List<OpViews.DoctorOption> doctorsToday() {
    LocalDate day = businessDate.today();
    Map<Long, Long> waiting =
        store.day(day, null).stream()
            .filter(v -> OpRules.OPEN.contains(v.status()))
            .collect(Collectors.groupingBy(VisitStore.Visit::doctorId, Collectors.counting()));
    return doctors.doctors().stream()
        .filter(DoctorRef::active)
        .map(
            d -> {
              Optional<DoctorCatalog.Slot> slot = slotOn(d, day);
              return new OpViews.DoctorOption(
                  d.id(),
                  d.name(),
                  d.qualification(),
                  d.departmentName(),
                  d.room(),
                  d.newFee(),
                  d.revisitFee(),
                  slot.isPresent(),
                  slot.map(s -> HOURS.format(s.start()) + "–" + HOURS.format(s.end())).orElse(null),
                  waiting.getOrDefault(d.id(), 0L));
            })
        .sorted(
            (a, b) ->
                a.availableToday() == b.availableToday()
                    ? a.name().compareToIgnoreCase(b.name())
                    : a.availableToday() ? -1 : 1)
        .toList();
  }

  @Transactional(readOnly = true)
  public OpViews.FeePreview preview(long patientId, long doctorId, boolean emergency) {
    PatientRef patient = patient(patientId);
    DoctorRef doctor = doctor(doctorId, emergency);
    OpRules.Decision d = decide(patient, doctor, emergency);
    String note =
        switch (d.type()) {
          case FOLLOW_UP -> "Free return: a paid visit in this department within the free period.";
          case REVISIT -> "Has seen this doctor before.";
          case EMERGENCY -> "Emergency consultation.";
          case NEW -> "First visit to this doctor.";
        };
    return new OpViews.FeePreview(d.type().name(), d.fee(), patient.registrationFeeStatus(), note);
  }

  @Transactional
  public OpViews.Visit create(long patientId, long doctorId, boolean emergency, List<Part> pay) {
    PatientRef patient = patient(patientId);
    if ("DUE".equals(patient.registrationFeeStatus())) {
      throw new BusinessRuleException(OpError.REGISTRATION_FEE);
    }
    DoctorRef doctor = doctor(doctorId, emergency);
    LocalDate day = businessDate.today();
    store.openFor(patientId, day).stream()
        .filter(v -> v.doctorId() == doctorId)
        .findFirst()
        .ifPresent(
            v -> {
              throw new ConflictException(OpError.ALREADY_WAITING, doctor.name(), v.token());
            });
    OpRules.Decision d = decide(patient, doctor, emergency);
    int no = store.nextToken(doctorId, day);
    String token = OpRules.token(doctor.departmentCode(), no);
    long id =
        store.insert(
            new VisitStore.NewVisit(
                patientId,
                doctorId,
                doctor.departmentId(),
                day,
                no,
                token,
                d.type().name(),
                emergency,
                d.fee(),
                LocalDateTime.now(clock),
                currentUser.id()));
    String billNo = null;
    if (d.fee().signum() > 0) {
      long tariffId =
          d.type() == OpRules.VisitType.REVISIT
              ? doctor.revisitFeeTariffId()
              : doctor.newFeeTariffId();
      String name =
          switch (d.type()) {
            case EMERGENCY -> "Emergency consultation";
            case REVISIT -> "Consultation (revisit)";
            default -> "Consultation (new visit)";
          };
      BillService.BillRef bill =
          bills.create(
              new BillService.NewBill(
                  BillKind.CONSULTATION,
                  patientId,
                  doctorId,
                  List.of(
                      new BillService.Line(
                          tariffId,
                          "OP-" + d.type().name(),
                          name + " · " + doctor.name(),
                          "Consultation",
                          BigDecimal.ONE,
                          d.fee())),
                  pay));
      store.setBill(id, bill.id());
      billNo = bill.billNo();
    }
    audit.record(
        "OP_VISIT_CREATED",
        "OP_VISIT",
        Long.toString(id),
        Map.of(
            "token",
            token,
            "doctorId",
            doctorId,
            "visitType",
            d.type().name(),
            "fee",
            d.fee().toPlainString(),
            "billNo",
            billNo == null ? "-" : billNo));
    log.info("OP visit created visitId={} type={}", id, d.type());
    return view(id);
  }

  @Transactional
  public OpViews.Visit cancel(long id, String reasonText) {
    String reason = tidy(reasonText, 200);
    if (reason == null) {
      throw new BusinessRuleException(OpError.REASON);
    }
    VisitStore.Visit v = store.lock(id).orElseThrow(NotFoundException::new);
    if (!List.of("WAITING", "VITALS_DONE", "NO_SHOW").contains(v.status())) {
      throw new ConflictException(OpError.STATE, label(v.status()));
    }
    if (!store.cancel(v, reason)) {
      throw new ConflictException(OpError.CHANGED);
    }
    audit.record("OP_VISIT_CANCELLED", "OP_VISIT", Long.toString(id), Map.of("token", v.token()));
    return view(id);
  }

  /** Counts each print of the OP sheet; the second and later are "Duplicate copy". */
  @Transactional
  public int printed(long id) {
    store.find(id).orElseThrow(NotFoundException::new);
    return store.printed(id);
  }

  // ---- Nurse ----------------------------------------------------------------------------------

  @Transactional(readOnly = true)
  public List<OpViews.Visit> vitalsQueue() {
    return views(
        store.day(businessDate.today(), null).stream()
            .filter(v -> List.of("WAITING", "VITALS_DONE").contains(v.status()))
            .toList());
  }

  @Transactional
  public OpViews.Visit saveVitals(long id, Map<String, String> readings) {
    VisitStore.Visit v = store.lock(id).orElseThrow(NotFoundException::new);
    if (!List.of("WAITING", "VITALS_DONE", "IN_CONSULTATION").contains(v.status())) {
      throw new ConflictException(OpError.STATE, label(v.status()));
    }
    Map<String, String> clean = OpRules.vitals(readings);
    String status = "WAITING".equals(v.status()) ? "VITALS_DONE" : v.status();
    if (!store.saveVitals(
        v, JSON.writeValueAsString(clean), status, currentUser.id(), LocalDateTime.now(clock))) {
      throw new ConflictException(OpError.CHANGED);
    }
    audit.record("OP_VITALS", "OP_VISIT", Long.toString(id), Map.of("readings", clean.size()));
    return view(id);
  }

  // ---- Doctor ---------------------------------------------------------------------------------

  /** The doctor the caller works for: their own, or the one an unlinked manager picks. */
  public long queueDoctor(Long requested) {
    Optional<DoctorRef> own = doctors.byUser(currentUser.id());
    if (own.isPresent()) {
      return own.get().id();
    }
    if (requested == null) {
      throw new PermissionDeniedException(OpError.NO_DOCTOR_PROFILE);
    }
    return requested;
  }

  @Transactional(readOnly = true)
  public List<OpViews.Visit> queue(long doctorId) {
    return views(
            store.day(businessDate.today(), doctorId).stream()
                .filter(
                    v ->
                        OpRules.OPEN.contains(v.status())
                            || "NO_SHOW".equals(v.status())
                            || "COMPLETED".equals(v.status())
                            || "REFERRED_IP".equals(v.status()))
                .toList())
        .stream()
        .filter(v -> !"PENDING".equals(v.feeStatus()))
        .toList();
  }

  @Transactional
  public OpViews.Visit callNext(long doctorId) {
    return waitingQueue(doctorId).stream()
        .findFirst()
        .map(v -> call(v.id(), doctorId))
        .orElseThrow(() -> new ConflictException(OpError.STATE, "empty: nobody is waiting"));
  }

  @Transactional
  public OpViews.Visit call(long id, long doctorId) {
    VisitStore.Visit v = mine(id, doctorId);
    if (!List.of("WAITING", "VITALS_DONE").contains(v.status())) {
      throw new ConflictException(OpError.STATE, label(v.status()));
    }
    if ("PENDING".equals(feeStatus(v, settledBills(List.of(v))))) {
      throw new ConflictException(OpError.FEE_PENDING);
    }
    if (!store.setStatus(v, "IN_CONSULTATION", LocalDateTime.now(clock), null)) {
      throw new ConflictException(OpError.CHANGED);
    }
    audit.record("OP_CALLED", "OP_VISIT", Long.toString(id), Map.of("token", v.token()));
    return view(id);
  }

  @Transactional
  public OpViews.Visit skip(long id, long doctorId) {
    VisitStore.Visit v = mine(id, doctorId);
    if (!List.of("WAITING", "VITALS_DONE", "IN_CONSULTATION").contains(v.status())) {
      throw new ConflictException(OpError.STATE, label(v.status()));
    }
    int maxSkips = number(MAX_SKIPS, 2);
    boolean noShow = v.skips() >= maxSkips;
    List<Integer> orders =
        new ArrayList<>(waitingQueue(doctorId).stream().map(VisitStore.Visit::queueOrder).toList());
    if (!orders.contains(v.queueOrder())) {
      orders.addFirst(v.queueOrder());
    }
    int order = OpRules.orderAfterSkip(orders, v.queueOrder(), number(SKIP_PLACES, 3));
    String back = v.vitals() == null ? "WAITING" : "VITALS_DONE";
    if (!store.skip(v, noShow ? v.queueOrder() : order, noShow ? "NO_SHOW" : back)) {
      throw new ConflictException(OpError.CHANGED);
    }
    audit.record(
        noShow ? "OP_NO_SHOW" : "OP_SKIPPED",
        "OP_VISIT",
        Long.toString(id),
        Map.of("token", v.token(), "skips", v.skips() + 1));
    return view(id);
  }

  @Transactional
  public OpViews.Visit restore(long id, long doctorId) {
    VisitStore.Visit v = mine(id, doctorId);
    if (!"NO_SHOW".equals(v.status())) {
      throw new ConflictException(OpError.STATE, label(v.status()));
    }
    int last =
        store.day(v.businessDate(), doctorId).stream()
            .mapToInt(VisitStore.Visit::queueOrder)
            .max()
            .orElse(0);
    if (!store.restore(v, last + 1000)) {
      throw new ConflictException(OpError.CHANGED);
    }
    audit.record("OP_RESTORED", "OP_VISIT", Long.toString(id), Map.of("token", v.token()));
    return view(id);
  }

  public VisitStore.Visit mine(long id, long doctorId) {
    VisitStore.Visit v = store.lock(id).orElseThrow(NotFoundException::new);
    if (v.doctorId() != doctorId) {
      throw new PermissionDeniedException(OpError.NOT_YOUR_PATIENT);
    }
    return v;
  }

  private List<VisitStore.Visit> waitingQueue(long doctorId) {
    List<VisitStore.Visit> waiting =
        store.day(businessDate.today(), doctorId).stream()
            .filter(v -> List.of("WAITING", "VITALS_DONE").contains(v.status()))
            .toList();
    Map<Long, Boolean> settled = settledBills(waiting);
    return waiting.stream().filter(v -> !"PENDING".equals(feeStatus(v, settled))).toList();
  }

  // ---- Desk, register, display ----------------------------------------------------------------

  @Transactional(readOnly = true)
  public OpViews.Desk desk(LocalDate date) {
    LocalDate day = date == null ? businessDate.today() : date;
    List<OpViews.Visit> visits = views(store.day(day, null));
    Map<Long, List<OpViews.Visit>> byDoctor =
        visits.stream().collect(Collectors.groupingBy(OpViews.Visit::doctorId));
    List<OpViews.DoctorDay> rows = new ArrayList<>();
    for (DoctorRef d : doctors.doctors()) {
      List<OpViews.Visit> mine = byDoctor.getOrDefault(d.id(), List.of());
      if (mine.isEmpty() && (!d.active() || slotOn(d, day).isEmpty())) {
        continue;
      }
      rows.add(
          new OpViews.DoctorDay(
              d.id(),
              d.name(),
              d.departmentName(),
              d.room(),
              mine.stream()
                  .filter(v -> List.of("WAITING", "VITALS_DONE").contains(v.status()))
                  .filter(v -> !"PENDING".equals(v.feeStatus()))
                  .count(),
              mine.stream()
                  .filter(v -> "PENDING".equals(v.feeStatus()) && OpRules.OPEN.contains(v.status()))
                  .count(),
              mine.stream()
                  .filter(v -> List.of("COMPLETED", "REFERRED_IP").contains(v.status()))
                  .count(),
              mine.stream()
                  .filter(v -> "IN_CONSULTATION".equals(v.status()))
                  .map(OpViews.Visit::token)
                  .findFirst()
                  .orElse(null)));
    }
    return new OpViews.Desk(day, rows, visits);
  }

  @Transactional(readOnly = true)
  public OpViews.Page register(VisitStore.Filter f, int page, int size) {
    return new OpViews.Page(views(store.register(f, page, size)), store.count(f), page, size);
  }

  @Transactional(readOnly = true)
  public List<OpViews.DisplayDoctor> display() {
    Map<Long, List<OpViews.Visit>> byDoctor =
        views(store.day(businessDate.today(), null)).stream()
            .filter(v -> !"PENDING".equals(v.feeStatus()))
            .collect(Collectors.groupingBy(OpViews.Visit::doctorId));
    List<OpViews.DisplayDoctor> out = new ArrayList<>();
    for (DoctorRef d : doctors.doctors()) {
      List<OpViews.Visit> mine = byDoctor.get(d.id());
      if (mine == null) {
        continue;
      }
      Optional<OpViews.Visit> now =
          mine.stream().filter(v -> "IN_CONSULTATION".equals(v.status())).findFirst();
      out.add(
          new OpViews.DisplayDoctor(
              d.name(),
              d.room(),
              now.map(OpViews.Visit::token).orElse(null),
              now.map(OpViews.Visit::patientName).orElse(null),
              mine.stream()
                  .filter(v -> List.of("WAITING", "VITALS_DONE").contains(v.status()))
                  .limit(5)
                  .map(v -> v.token() + " · " + v.patientName())
                  .toList()));
    }
    return out;
  }

  // ---- Shared ---------------------------------------------------------------------------------

  @Transactional(readOnly = true)
  public OpViews.Visit view(long id) {
    return views(List.of(store.find(id).orElseThrow(NotFoundException::new))).getFirst();
  }

  @Transactional(readOnly = true)
  public List<OpViews.Visit> history(long patientId, long exceptId) {
    return views(store.history(patientId, 10).stream().filter(v -> v.id() != exceptId).toList());
  }

  /** Newest first, for the patient profile. */
  @Transactional(readOnly = true)
  public List<OpViews.Visit> ofPatient(long patientId) {
    return views(store.history(patientId, PATIENT_ROWS));
  }

  /** How many different patients came to OP this month; a cancelled visit is not a visit. */
  @Transactional(readOnly = true)
  public OpViews.Visited visitedThisMonth() {
    LocalDate today = businessDate.today();
    return new OpViews.Visited(store.patientsSeen(today.withDayOfMonth(1), today));
  }

  List<OpViews.Visit> views(List<VisitStore.Visit> rows) {
    if (rows.isEmpty()) {
      return List.of();
    }
    Map<Long, DoctorRef> docs =
        doctors.doctors().stream().collect(Collectors.toMap(DoctorRef::id, Function.identity()));
    Map<Long, PatientRef> people = new HashMap<>();
    rows.forEach(v -> people.computeIfAbsent(v.patientId(), id -> patients.byId(id).orElse(null)));
    Map<Long, BillService.BillRef> billRefs =
        bills
            .byIds(
                rows.stream()
                    .map(VisitStore.Visit::billId)
                    .filter(java.util.Objects::nonNull)
                    .toList())
            .stream()
            .collect(Collectors.toMap(BillService.BillRef::id, Function.identity()));
    Map<Long, Boolean> settled = new HashMap<>();
    billRefs.values().forEach(b -> settled.put(b.id(), b.settled()));
    return rows.stream()
        .map(
            v -> {
              DoctorRef d = docs.get(v.doctorId());
              PatientRef p = people.get(v.patientId());
              BillService.BillRef bill = v.billId() == null ? null : billRefs.get(v.billId());
              return new OpViews.Visit(
                  v.id(),
                  v.businessDate(),
                  v.token(),
                  v.patientId(),
                  p == null ? "" : p.uhid(),
                  p == null ? "" : p.fullName(),
                  p == null ? "" : p.gender(),
                  p == null ? "" : p.ageText(),
                  p == null ? "" : p.mobile(),
                  p == null ? null : p.allergies(),
                  v.doctorId(),
                  d == null ? "" : d.name(),
                  d == null ? "" : d.departmentName(),
                  d == null ? null : d.room(),
                  v.visitType(),
                  v.emergency(),
                  v.fee(),
                  v.billId(),
                  bill == null ? null : bill.billNo(),
                  feeStatus(v, settled),
                  v.status(),
                  v.skips(),
                  readVitals(v.vitals()),
                  v.createdAt(),
                  v.calledAt(),
                  v.completedAt(),
                  v.cancelReason(),
                  v.admitReason());
            })
        .toList();
  }

  private Map<Long, Boolean> settledBills(Collection<VisitStore.Visit> rows) {
    Map<Long, Boolean> out = new HashMap<>();
    bills
        .byIds(
            rows.stream().map(VisitStore.Visit::billId).filter(java.util.Objects::nonNull).toList())
        .forEach(b -> out.put(b.id(), b.settled()));
    return out;
  }

  private static String feeStatus(VisitStore.Visit v, Map<Long, Boolean> settled) {
    if (v.fee().signum() == 0) {
      return "FREE";
    }
    return v.billId() != null && Boolean.TRUE.equals(settled.get(v.billId())) ? "PAID" : "PENDING";
  }

  private Map<String, String> readVitals(String raw) {
    if (raw == null) {
      return null;
    }
    return JSON.readValue(raw, new TypeReference<Map<String, String>>() {});
  }

  private OpRules.Decision decide(PatientRef patient, DoctorRef doctor, boolean emergency) {
    LocalDateTime now = LocalDateTime.now(clock);
    int hours = number(FREE_HOURS, 48);
    List<VisitStore.Visit> charged = store.chargedSince(patient.id(), now.minusHours(hours));
    Map<Long, Boolean> settled = settledBills(charged);
    List<OpRules.PaidVisit> paid =
        charged.stream()
            .filter(v -> "PAID".equals(feeStatus(v, settled)))
            .map(v -> new OpRules.PaidVisit(v.departmentId(), v.createdAt()))
            .toList();
    BigDecimal emergencyFee = settings.amount(EMERGENCY_FEE).orElse(doctor.newFee());
    return OpRules.decide(
        emergency,
        emergencyFee,
        doctor.departmentId(),
        now,
        paid,
        hours,
        store.seenBefore(patient.id(), doctor.id()),
        doctor.newFee(),
        doctor.revisitFee());
  }

  private PatientRef patient(long id) {
    return patients.byId(id).orElseThrow(() -> new BusinessRuleException(OpError.UNKNOWN_PATIENT));
  }

  /** An active doctor with OP hours today; an emergency may go to any active doctor. */
  private DoctorRef doctor(long id, boolean emergency) {
    DoctorRef d =
        doctors
            .doctor(id)
            .filter(DoctorRef::active)
            .orElseThrow(() -> new BusinessRuleException(OpError.DOCTOR));
    if (!emergency && slotOn(d, businessDate.today()).isEmpty()) {
      throw new BusinessRuleException(OpError.DOCTOR);
    }
    return d;
  }

  private static Optional<DoctorCatalog.Slot> slotOn(DoctorRef d, LocalDate day) {
    int weekday = day.getDayOfWeek().getValue() % 7;
    return d.schedule().stream().filter(s -> s.weekday() == weekday).findFirst();
  }

  private int number(String key, int fallback) {
    return settings.amount(key).map(BigDecimal::intValue).filter(n -> n > 0).orElse(fallback);
  }

  static String label(String status) {
    return switch (status) {
      case "WAITING" -> "waiting";
      case "VITALS_DONE" -> "waiting (vitals done)";
      case "IN_CONSULTATION" -> "with the doctor";
      case "COMPLETED" -> "completed";
      case "REFERRED_IP" -> "referred for admission";
      case "NO_SHOW" -> "marked no-show";
      case "CANCELLED" -> "cancelled";
      default -> status.toLowerCase(java.util.Locale.ROOT);
    };
  }

  static String tidy(String s, int max) {
    if (s == null || s.isBlank()) {
      return null;
    }
    String t = s.strip();
    return t.length() > max ? t.substring(0, max) : t;
  }

  static final Set<String> TEST_CATEGORIES =
      Set.of("INVESTIGATION", "LAB", "PROCEDURE", "NURSING_SERVICE", "OTHER");
}
