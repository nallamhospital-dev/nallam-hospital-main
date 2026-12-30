package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.domain.LabDeskRules;
import com.nallam.hms.common.lab.domain.LabDeskRules.Facts;
import com.nallam.hms.common.lab.domain.LabDeskRules.Gate;
import com.nallam.hms.common.lab.domain.LabDeskRules.Point;
import com.nallam.hms.common.lab.domain.LabDeskRules.Stage;
import com.nallam.hms.common.lab.domain.LabError;
import com.nallam.hms.common.lab.infrastructure.LabDeskStore;
import com.nallam.hms.common.lab.infrastructure.LabDeskStore.DeskRow;
import com.nallam.hms.common.lab.infrastructure.LabDeskStore.TubeRow;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import com.nallam.hms.masters.api.DoctorCatalog;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The collection desk (docs/modules/07-lab-part2.md slice L2a): the Lab Worklist, calling a token,
 * drawing tubes by scan and the waiting-room screen.
 */
@Service
public class LabDesk {

  private static final int ALSO_CALLED = 3;
  private static final int NEXT_IN_LINE = 10;
  private static final Logger log = LoggerFactory.getLogger(LabDesk.class);

  public record Patient(
      long id, String name, String uhid, String gender, String ageText, String allergies) {}

  public record Tube(
      String code,
      String container,
      String sampleType,
      List<String> tests,
      List<String> testCodes,
      LocalDateTime collectedAt,
      LocalDateTime receivedAt) {}

  /** One worklist row. {@code type} is OP, REF, SELF or CAS as the demo prints it. */
  public record Row(
      long id,
      String sid,
      String token,
      String tokenStatus,
      LocalDateTime calledAt,
      String type,
      Point point,
      Priority priority,
      Patient patient,
      List<String> tests,
      String gate,
      String gateTone,
      Stage stage,
      int tubes,
      int collected,
      int onTheWay,
      int toEnter,
      int toVerify,
      boolean critical,
      List<String> onTheWayCodes,
      LocalDateTime waitingSince,
      boolean overTat,
      String billNo,
      int version) {}

  public record Worklist(
      List<Row> collect, List<Row> receive, List<Row> results, List<Row> verify, List<Row> hold) {}

  public record Visit(
      long id,
      String sid,
      String token,
      String tokenStatus,
      String type,
      Point point,
      Priority priority,
      Patient patient,
      String doctor,
      String clinicalNotes,
      LocalDateTime createdAt,
      LocalDateTime reportDueAt,
      String gate,
      String gateTone,
      boolean cleared,
      Stage stage,
      String billNo,
      List<Tube> tubes,
      int version) {}

  public record Token(String token, Priority priority) {}

  /** The waiting-room screen: tokens only, never names (K11 §6). */
  public record Display(String nowCalling, List<String> alsoCalled, List<Token> next, int more) {}

  private final LabDeskStore store;
  private final LabKits kits;
  private final PatientDirectory patients;
  private final DoctorCatalog doctors;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  LabDesk(
      LabDeskStore store,
      LabKits kits,
      PatientDirectory patients,
      DoctorCatalog doctors,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.kits = kits;
    this.patients = patients;
    this.doctors = doctors;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public Worklist worklist() {
    List<DeskRow> rows = store.waiting();
    Map<Long, List<TubeRow>> tubes = tubesOf(rows);
    Map<Long, Patient> people = new HashMap<>();
    LocalDateTime now = LocalDateTime.now(clock);
    List<Row> collect = new ArrayList<>();
    List<Row> receive = new ArrayList<>();
    List<Row> results = new ArrayList<>();
    List<Row> verify = new ArrayList<>();
    List<Row> hold = new ArrayList<>();
    for (DeskRow r : rows) {
      Stage stage = LabDeskRules.stage(facts(r));
      if (stage == Stage.NONE && r.toEnter() == 0 && r.toVerify() == 0) {
        continue;
      }
      List<TubeRow> drawn = tubes.getOrDefault(r.id(), List.of());
      Row row = row(r, stage, drawn, people, now, r.createdAt());
      switch (stage) {
        case COLLECT -> collect.add(row);
        case HOLD -> hold.add(row);
        default -> {}
      }
      if (r.onTheWay() > 0) {
        receive.add(
            row(r, stage, drawn, people, now, earliest(drawn, false).orElse(r.createdAt())));
      }
      if (r.toEnter() > 0) {
        results.add(row(r, stage, drawn, people, now, earliest(drawn, true).orElse(r.createdAt())));
      }
      if (r.toVerify() > 0) {
        verify.add(row(r, stage, drawn, people, now, r.enteredSince()));
      }
    }
    Comparator<Row> queue = LabDeskRules.queue(Row::priority, Row::token, Row::id);
    collect.sort(queue);
    hold.sort(queue);
    receive.sort(
        Comparator.comparing(Row::waitingSince, Comparator.nullsLast(Comparator.naturalOrder())));
    results.sort(queue);
    verify.sort(Comparator.comparing((Row x) -> !x.critical()).thenComparing(queue));
    return new Worklist(collect, receive, results, verify, hold);
  }

  @Transactional(readOnly = true)
  public Visit visit(long visitId) {
    DeskRow r = store.find(visitId).orElseThrow(NotFoundException::new);
    return view(r);
  }

  /** LR-3 and the wrong-patient check; a second scan of the same tube changes nothing. */
  @Transactional
  public Visit collect(long visitId, String scanned) {
    String code = scanned == null ? "" : scanned.strip();
    long owner = store.visitOfTube(code).orElse(-1L);
    if (owner != visitId) {
      throw new BusinessRuleException(LabError.WRONG_LABEL);
    }
    DeskRow r = store.find(visitId).orElseThrow(NotFoundException::new);
    Gate gate = LabDeskRules.gate(facts(r));
    if (!gate.cleared()) {
      throw new ConflictException(LabError.NOT_CLEARED, gate.label());
    }
    if (store.collect(visitId, code, LocalDateTime.now(clock), currentUser.id())) {
      store.finishTokenIfAllDrawn(visitId);
      kits.drawn(code);
      audit.record(
          "LAB_TUBE_COLLECTED",
          "LAB_VISIT",
          Long.toString(visitId),
          Map.of("sid", r.sid(), "tube", code));
      log.info("Lab tube collected visitId={} tube={}", visitId, code);
    }
    return view(store.find(visitId).orElseThrow());
  }

  /** Shows the token on the waiting-room screen; only cleared counter tokens are called. */
  @Transactional
  public Visit call(long visitId, int version) {
    DeskRow r = store.find(visitId).orElseThrow(NotFoundException::new);
    Facts f = facts(r);
    Gate gate = LabDeskRules.gate(f);
    if (!gate.cleared()) {
      throw new ConflictException(LabError.NOT_CLEARED, gate.label());
    }
    if (!LabDeskRules.onDisplay(f, LabDeskRules.point(r.credit()))) {
      throw new ConflictException(LabError.NO_CALL);
    }
    if (!store.call(visitId, version, LocalDateTime.now(clock), currentUser.id())) {
      throw new ConflictException(LabError.CHANGED);
    }
    audit.record(
        "LAB_TOKEN_CALLED",
        "LAB_VISIT",
        Long.toString(visitId),
        Map.of("sid", r.sid(), "token", r.token()));
    return view(store.find(visitId).orElseThrow());
  }

  @Transactional(readOnly = true)
  public Display display() {
    LocalDate today = businessDate.today();
    List<DeskRow> shown =
        store.waiting().stream()
            .filter(r -> today.equals(r.businessDate()))
            .filter(r -> LabDeskRules.onDisplay(facts(r), LabDeskRules.point(r.credit())))
            .toList();
    List<DeskRow> called =
        shown.stream()
            .filter(r -> "CALLED".equals(r.tokenStatus()) && r.calledAt() != null)
            .sorted(Comparator.comparing(DeskRow::calledAt).reversed())
            .toList();
    List<DeskRow> waiting =
        shown.stream()
            .filter(r -> !"CALLED".equals(r.tokenStatus()))
            .sorted(LabDeskRules.queue(DeskRow::priority, DeskRow::token, DeskRow::id))
            .toList();
    return new Display(
        called.isEmpty() ? null : called.getFirst().token(),
        called.stream().skip(1).limit(ALSO_CALLED).map(DeskRow::token).toList(),
        waiting.stream().limit(NEXT_IN_LINE).map(r -> new Token(r.token(), r.priority())).toList(),
        Math.max(0, waiting.size() - NEXT_IN_LINE));
  }

  private Visit view(DeskRow r) {
    Facts f = facts(r);
    Gate gate = LabDeskRules.gate(f);
    List<TubeRow> rows = store.tubes(List.of(r.id()));
    String doctor =
        r.doctorId() == null
            ? null
            : doctors.doctor(r.doctorId()).map(DoctorCatalog.DoctorRef::name).orElse(null);
    return new Visit(
        r.id(),
        r.sid(),
        r.token(),
        r.tokenStatus(),
        type(r),
        LabDeskRules.point(r.credit()),
        r.priority(),
        patient(r.patientId(), new HashMap<>()),
        doctor,
        r.clinicalNotes(),
        r.createdAt(),
        r.reportDueAt(),
        gate.label(),
        gate.tone(),
        gate.cleared(),
        LabDeskRules.stage(f),
        r.billNo(),
        tubes(rows),
        r.version());
  }

  private Row row(
      DeskRow r,
      Stage stage,
      List<TubeRow> tubeRows,
      Map<Long, Patient> people,
      LocalDateTime now,
      LocalDateTime since) {
    Gate gate = LabDeskRules.gate(facts(r));
    return new Row(
        r.id(),
        r.sid(),
        r.token(),
        r.tokenStatus(),
        r.calledAt(),
        type(r),
        LabDeskRules.point(r.credit()),
        r.priority(),
        patient(r.patientId(), people),
        tubeRows.stream().map(TubeRow::testCode).distinct().toList(),
        gate.label(),
        gate.tone(),
        stage,
        r.tubes(),
        r.collected(),
        r.onTheWay(),
        r.toEnter(),
        r.toVerify(),
        r.critical() && (currentUser.has("lab.work") || currentUser.has("lab.verify")),
        tubeRows.stream()
            .filter(t -> t.collectedAt() != null && t.receivedAt() == null)
            .map(TubeRow::code)
            .distinct()
            .toList(),
        since,
        r.reportDueAt() != null && now.isAfter(r.reportDueAt()),
        r.billNo(),
        r.version());
  }

  /** When the wait at this step began: the first tube received, or else the first on its way. */
  private static Optional<LocalDateTime> earliest(List<TubeRow> tubes, boolean received) {
    return tubes.stream()
        .filter(t -> t.collectedAt() != null && (t.receivedAt() != null) == received)
        .map(received ? TubeRow::receivedAt : TubeRow::collectedAt)
        .min(Comparator.naturalOrder());
  }

  private static List<Tube> tubes(List<TubeRow> rows) {
    Map<String, List<TubeRow>> byCode =
        rows.stream()
            .collect(Collectors.groupingBy(TubeRow::code, LinkedHashMap::new, Collectors.toList()));
    return byCode.values().stream()
        .map(
            ts -> {
              TubeRow t = ts.getFirst();
              return new Tube(
                  t.code(),
                  t.container(),
                  t.sampleType(),
                  ts.stream().map(TubeRow::test).toList(),
                  ts.stream().map(TubeRow::testCode).toList(),
                  t.collectedAt(),
                  t.receivedAt());
            })
        .toList();
  }

  private Map<Long, List<TubeRow>> tubesOf(List<DeskRow> rows) {
    return store.tubes(rows.stream().map(DeskRow::id).toList()).stream()
        .collect(Collectors.groupingBy(TubeRow::visitId));
  }

  private Patient patient(long id, Map<Long, Patient> cache) {
    return cache.computeIfAbsent(
        id,
        k -> {
          PatientRef p = patients.byId(k).orElse(null);
          return p == null
              ? new Patient(k, "Unknown patient", null, null, null, null)
              : new Patient(p.id(), p.fullName(), p.uhid(), p.gender(), p.ageText(), p.allergies());
        });
  }

  private static String type(DeskRow r) {
    if ("EMERGENCY".equals(r.credit())) {
      return "CAS";
    }
    return switch (Objects.requireNonNull(r.cameBy())) {
      case DOCTOR -> "OP";
      case OUTSIDE -> "REF";
      case SELF -> "SELF";
    };
  }

  private static Facts facts(DeskRow r) {
    return new Facts(
        r.open(), r.billStatus(), r.credit(), r.released(), r.tubes(), r.collected(), r.onTheWay());
  }
}
