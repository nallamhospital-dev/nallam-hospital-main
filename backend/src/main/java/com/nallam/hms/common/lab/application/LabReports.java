package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.domain.LabDeskRules;
import com.nallam.hms.common.lab.domain.LabError;
import com.nallam.hms.common.lab.domain.LabResultRules;
import com.nallam.hms.common.lab.infrastructure.LabReportStore;
import com.nallam.hms.common.lab.infrastructure.LabReportStore.Amendment;
import com.nallam.hms.common.lab.infrastructure.LabReportStore.ValueChange;
import com.nallam.hms.common.lab.infrastructure.LabReportStore.VisitRow;
import com.nallam.hms.common.lab.infrastructure.LabResultStore;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Call;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Head;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.ResultSet;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.TestRow;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Value;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.VisitFacts;
import com.nallam.hms.masters.api.DoctorCatalog;
import com.nallam.hms.masters.api.LabTestCatalog;
import com.nallam.hms.masters.api.LabTestCatalog.Format;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.files.FileStore;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The released report (docs/modules/07-lab-part2.md slice L2d): one combined report per SID,
 * amendments (LR-25), confidential tests (LR-26), the report desk and the hand-over (LR-16, LR-17).
 */
@Service
public class LabReports {

  private static final int DEFAULT_KEEP_DAYS = 15;
  private static final int HANDED_DAYS = 30;
  private static final int MAX_REASON = 300;

  public record ReportRow(
      String name, String value, String unit, String range, String flag, boolean amended) {}

  public record AmendmentLine(
      int no,
      String reason,
      List<ValueChange> changes,
      String by,
      LocalDateTime at,
      LocalDateTime replaced) {}

  public record CallLine(String toName, String by, LocalDateTime at) {}

  public record ReportTest(
      long orderItemId,
      String name,
      String department,
      String sampleType,
      String method,
      String note,
      String reportNo,
      List<ReportRow> rows,
      List<CallLine> calls,
      List<AmendmentLine> amendments,
      String testedBy,
      String signer,
      boolean signature,
      LocalDateTime signedAt) {}

  /**
   * @param locked a confidential test and the reader is not lab staff: nothing but the SID is sent
   * @param superseded an earlier version, before an amendment
   * @param copies how often it was printed before
   */
  public record Report(
      long visitId,
      String sid,
      boolean locked,
      boolean superseded,
      boolean confidential,
      int copies,
      String patientName,
      String uhid,
      String gender,
      String ageText,
      Boolean pregnant,
      String doctor,
      String cameBy,
      LocalDateTime collectedAt,
      LocalDateTime receivedAt,
      LocalDateTime reportedAt,
      String establishmentRegNo,
      List<ReportTest> tests,
      List<String> pending) {}

  public enum Status {
    PARTIAL,
    READY,
    SENT,
    HANDED_OVER
  }

  public record DeskLine(
      long id,
      String sid,
      String patientName,
      String uhid,
      String mobile,
      String doctor,
      String tests,
      boolean confidential,
      Status status,
      boolean uncollected,
      boolean amendedSinceHandover,
      BigDecimal due,
      LocalDateTime createdAt,
      LocalDateTime readyAt,
      LocalDateTime handedOverAt,
      String handedToName) {}

  public enum HandTo {
    SELF,
    ATTENDER,
    DOCTOR_STAFF
  }

  public record HandOver(HandTo to, String name, boolean counselled, boolean authorised) {}

  private final LabReportStore store;
  private final LabResultStore results;
  private final LabResults entry;
  private final LabSigning signing;
  private final LabRegister register;
  private final LabTestCatalog catalog;
  private final PatientDirectory patients;
  private final DoctorCatalog doctors;
  private final FileStore files;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  LabReports(
      LabReportStore store,
      LabResultStore results,
      LabResults entry,
      LabSigning signing,
      LabRegister register,
      LabTestCatalog catalog,
      PatientDirectory patients,
      DoctorCatalog doctors,
      FileStore files,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.results = results;
    this.entry = entry;
    this.signing = signing;
    this.register = register;
    this.catalog = catalog;
    this.patients = patients;
    this.doctors = doctors;
    this.files = files;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  /**
   * @param asOf shows the report as it stood just before this moment; null for the present one
   */
  @Transactional
  public Report report(long visitId, LocalDateTime asOf) {
    VisitRow v = store.visit(visitId).orElseThrow(NotFoundException::new);
    List<TestRow> all = live(results.tests(visitId));
    Map<Long, Format> formats = formats(all);
    boolean confidential = confidential(all, formats);
    if (confidential && !labStaff()) {
      seen(v, "LAB_REPORT_VIEW_REFUSED", confidential, asOf);
      return locked(v);
    }
    List<Long> ids = all.stream().map(TestRow::orderItemId).toList();
    Map<Long, ResultSet> sets = results.sets(ids);
    Map<Long, List<Value>> values = results.values(ids);
    Map<Long, List<Amendment>> amendments = store.amendments(ids);
    Map<Long, List<Call>> calls = results.calls(ids);
    Map<Long, String> names = names(sets, amendments, calls);
    List<ReportTest> tests = new ArrayList<>();
    List<String> pending = new ArrayList<>();
    boolean superseded = false;
    int copies = 0;
    LocalDateTime reported = null;
    for (TestRow r : all) {
      ResultSet set = sets.get(r.orderItemId());
      Head head = head(set, formats.get(r.tariffId()));
      if (set == null || set.verifiedAt() == null) {
        pending.add(head.name());
        continue;
      }
      if (asOf != null && set.verifiedAt().isAfter(asOf)) {
        continue;
      }
      List<Amendment> list = amendments.getOrDefault(r.orderItemId(), List.of());
      Optional<Amendment> later =
          asOf == null
              ? Optional.empty()
              : list.stream().filter(a -> !a.at().isBefore(asOf)).findFirst();
      superseded |= later.isPresent();
      copies = Math.max(copies, set.printCount());
      reported =
          reported == null || set.verifiedAt().isAfter(reported) ? set.verifiedAt() : reported;
      tests.add(
          test(
              r,
              set,
              head,
              later.map(Amendment::prevValues).orElse(values.get(r.orderItemId())),
              later.map(a -> list.stream().filter(x -> x.no() < a.no()).toList()).orElse(list),
              later,
              calls.getOrDefault(r.orderItemId(), List.of()),
              names));
    }
    if (tests.isEmpty()) {
      throw new NotFoundException();
    }
    seen(v, "LAB_REPORT_VIEWED", confidential, superseded ? asOf : null);
    PatientRef p = patients.byId(v.patientId()).orElse(null);
    return new Report(
        v.id(),
        v.sid(),
        false,
        superseded,
        confidential,
        copies,
        p == null ? "Unknown patient" : p.fullName(),
        p == null ? null : p.uhid(),
        p == null ? null : p.gender(),
        p == null ? null : p.ageText(),
        v.pregnant(),
        doctorOf(v),
        v.cameBy(),
        v.collectedAt(),
        v.receivedAt(),
        reported,
        signing.establishmentRegNo(),
        tests,
        superseded ? List.of() : pending);
  }

  private static ReportTest test(
      TestRow r,
      ResultSet set,
      Head head,
      List<Value> values,
      List<Amendment> amendments,
      Optional<Amendment> replacedBy,
      List<Call> calls,
      Map<Long, String> names) {
    Map<String, Value> byName =
        values.stream().collect(Collectors.toMap(Value::name, Function.identity()));
    Set<String> changed =
        amendments.stream()
            .flatMap(a -> a.changes().stream())
            .map(ValueChange::name)
            .collect(Collectors.toSet());
    return new ReportTest(
        r.orderItemId(),
        head.name(),
        head.department(),
        head.sampleType(),
        head.method(),
        head.note(),
        set.reportNo(),
        set.format().stream()
            .map(
                a -> {
                  Value x = byName.get(a.name());
                  return new ReportRow(
                      a.name(),
                      x == null ? null : x.value(),
                      a.unit(),
                      LabResultRules.rangeText(a),
                      x == null ? "" : x.flag(),
                      changed.contains(a.name()));
                })
            .toList(),
        replacedBy.isPresent()
            ? List.of()
            : calls.stream()
                .filter(c -> "INFORMED".equals(c.outcome()))
                .map(c -> new CallLine(c.toName(), names.get(c.by()), c.at()))
                .toList(),
        amendments.stream()
            .map(
                a ->
                    new AmendmentLine(
                        a.no(),
                        a.reason(),
                        a.changes(),
                        names.get(a.by()),
                        a.at(),
                        a.prevSignedAt()))
            .toList(),
        names.get(set.enteredBy()),
        replacedBy.map(Amendment::prevSigner).orElse(LabResults.signer(set)),
        replacedBy.isEmpty() && set.signatureFileId() != null,
        replacedBy
            .map(Amendment::prevSignedAt)
            .orElse(set.amendedAt() == null ? set.verifiedAt() : set.amendedAt()));
  }

  /** The signature printed on the present report of one test. */
  @Transactional(readOnly = true)
  public FileStore.Opened signature(long orderItemId) {
    long visitId = results.visitOfItem(orderItemId).orElseThrow(NotFoundException::new);
    List<TestRow> all = live(results.tests(visitId));
    if (confidential(all, formats(all)) && !labStaff()) {
      throw new NotFoundException();
    }
    ResultSet set = results.sets(List.of(orderItemId)).get(orderItemId);
    if (set == null || set.verifiedAt() == null || set.signatureFileId() == null) {
      throw new NotFoundException();
    }
    return files.open(set.signatureFileId()).orElseThrow(NotFoundException::new);
  }

  /** Counts a print; the next one says "Duplicate copy". */
  @Transactional
  public void printed(long visitId) {
    VisitRow v = store.visit(visitId).orElseThrow(NotFoundException::new);
    List<TestRow> all = live(results.tests(visitId));
    if (confidential(all, formats(all)) && !labStaff()) {
      throw new NotFoundException();
    }
    int before =
        results.sets(all.stream().map(TestRow::orderItemId).toList()).values().stream()
            .filter(s -> s.verifiedAt() != null)
            .mapToInt(ResultSet::printCount)
            .max()
            .orElseThrow(NotFoundException::new);
    store.printed(visitId);
    audit.record(
        "LAB_REPORT_PRINTED",
        "LAB_VISIT",
        Long.toString(visitId),
        Map.of("sid", v.sid(), "copy", before + 1));
  }

  /**
   * LR-25: a released report changes only here; the version it replaces is kept with its signer.
   */
  @Transactional
  public LabResults.Visit amend(
      long orderItemId, int version, Map<String, String> input, String reasonText) {
    long visitId = results.visitOfItem(orderItemId).orElseThrow(NotFoundException::new);
    results.lockForWork(visitId);
    VisitFacts v = results.visit(visitId).orElseThrow(NotFoundException::new);
    ResultSet set = results.sets(List.of(orderItemId)).get(orderItemId);
    if (!v.open() || set == null || set.verifiedAt() == null) {
      throw new ConflictException(LabError.NOT_RELEASED);
    }
    long me = currentUser.id();
    if (!currentUser.has(LabSigning.VERIFY)
        || (signing.policy().signatoryOnly() && signing.signatory(me).isEmpty())) {
      throw new BusinessRuleException(LabError.NOT_SIGNATORY);
    }
    String reason = LabResults.tidy(reasonText, MAX_REASON);
    if (reason == null) {
      throw new BusinessRuleException(LabError.AMEND_REASON);
    }
    LabResults.Checked now = LabResults.check(set.format(), input);
    List<Value> old = results.values(List.of(orderItemId)).get(orderItemId);
    Map<String, Value> was =
        old.stream().collect(Collectors.toMap(Value::name, Function.identity()));
    List<Value> different =
        now.values().stream().filter(x -> !x.value().equals(was.get(x.name()).value())).toList();
    if (different.isEmpty()) {
      throw new BusinessRuleException(LabError.AMEND_NOTHING);
    }
    boolean news =
        different.stream()
            .anyMatch(
                x ->
                    LabResultRules.critical(x.flag())
                        || LabResultRules.critical(was.get(x.name()).flag()));
    LocalDateTime at = LocalDateTime.now(clock);
    Amendment a =
        new Amendment(
            orderItemId,
            set.amendmentNo() + 1,
            reason,
            different.stream()
                .map(x -> new ValueChange(x.name(), was.get(x.name()).value(), x.value()))
                .toList(),
            old,
            LabResults.signer(set),
            set.amendedAt() == null ? set.verifiedAt() : set.amendedAt(),
            me,
            at);
    if (!store.amend(
        a,
        version,
        signing.signature(me),
        now.critical(),
        now.critical() ? (news ? at : set.criticalSince()) : null)) {
      throw new ConflictException(LabError.CHANGED);
    }
    results.replaceValues(orderItemId, now.values(), now.numbers());
    Format test =
        results.tests(visitId).stream()
            .filter(r -> r.orderItemId() == orderItemId)
            .findFirst()
            .map(r -> formats(List.of(r)).get(r.tariffId()))
            .orElse(null);
    audit.record(
        "LAB_REPORT_AMENDED",
        "LAB_ORDER",
        Long.toString(orderItemId),
        Map.of(
            "sid",
            v.sid(),
            "amendment",
            a.no(),
            "changes",
            test != null && test.confidential()
                ? LabResults.CONFIDENTIAL
                : a.changes().stream()
                    .map(c -> c.name() + " " + c.from() + " → " + c.to())
                    .toList(),
            "reason",
            reason));
    if (now.critical() && news) {
      entry.alertCritical(v, now.values());
    }
    register.released(v, orderItemId, test, now.values());
    return entry.visit(visitId);
  }

  @Transactional(readOnly = true)
  public List<DeskLine> desk() {
    LocalDateTime now = LocalDateTime.now(clock);
    List<LabReportStore.DeskRow> rows = store.desk(now.minusDays(HANDED_DAYS));
    int keep = signing.number("lab.reportKeepDays", DEFAULT_KEEP_DAYS);
    Map<Long, PatientRef> people = new HashMap<>();
    Set<Long> tariffs = new HashSet<>();
    rows.forEach(r -> tariffs.addAll(ids(r.tariffIds())));
    Set<Long> secret =
        catalog.formats(tariffs).stream()
            .filter(Format::confidential)
            .map(Format::tariffId)
            .collect(Collectors.toSet());
    return rows.stream()
        .map(
            r -> {
              PatientRef p =
                  people.computeIfAbsent(r.patientId(), id -> patients.byId(id).orElse(null));
              boolean ready = r.verified() == r.live();
              boolean stale =
                  r.handedOverAt() != null
                      && r.lastAmendedAt() != null
                      && r.lastAmendedAt().isAfter(r.handedOverAt());
              Status status =
                  !ready
                      ? Status.PARTIAL
                      : r.handedOverAt() != null && !stale
                          ? Status.HANDED_OVER
                          : r.lastSentAt() != null
                                  && (r.lastAmendedAt() == null
                                      || r.lastSentAt().isAfter(r.lastAmendedAt()))
                              ? Status.SENT
                              : Status.READY;
              return new DeskLine(
                  r.id(),
                  r.sid(),
                  p == null ? "Unknown patient" : p.fullName(),
                  p == null ? null : p.uhid(),
                  p == null ? null : p.mobile(),
                  r.doctorId() == null ? r.outsideDoctor() : doctor(r.doctorId()),
                  r.tests(),
                  ids(r.tariffIds()).stream().anyMatch(secret::contains),
                  status,
                  (status == Status.READY || status == Status.SENT)
                      && !stale
                      && r.lastVerifiedAt().isBefore(now.minusDays(keep)),
                  stale,
                  r.due().max(BigDecimal.ZERO),
                  r.createdAt(),
                  ready ? r.lastVerifiedAt() : null,
                  r.handedOverAt(),
                  r.handedToName());
            })
        .toList();
  }

  /** LR-16: pay first (emergency excepted); LR-26: confidential only by the lab, in person. */
  @Transactional
  public LabResults.Visit handOver(long visitId, HandOver in) {
    if (LabDeskRules.billGoing(results.lockForWork(visitId))) {
      throw new ConflictException(LabError.BILL_GOING);
    }
    VisitRow v = store.visit(visitId).orElseThrow(NotFoundException::new);
    List<TestRow> all = live(results.tests(visitId));
    Map<Long, ResultSet> sets = results.sets(all.stream().map(TestRow::orderItemId).toList());
    if (!v.open()
        || all.isEmpty()
        || all.stream()
            .anyMatch(
                r ->
                    sets.get(r.orderItemId()) == null
                        || sets.get(r.orderItemId()).verifiedAt() == null)) {
      throw new ConflictException(LabError.REPORT_NOT_READY);
    }
    boolean amendedSince =
        v.handedOverAt() != null
            && sets.values().stream()
                .map(ResultSet::amendedAt)
                .filter(Objects::nonNull)
                .anyMatch(a -> a.isAfter(v.handedOverAt()));
    if (v.handedOverAt() != null && !amendedSince) {
      throw new ConflictException(LabError.HANDED_OVER);
    }
    boolean secret = confidential(all, formats(all));
    if (secret && !labStaff()) {
      throw new BusinessRuleException(LabError.LAB_HANDS_OVER);
    }
    if (signing.payBeforeHandover() && !"EMERGENCY".equals(v.credit()) && v.due().signum() > 0) {
      throw new ConflictException(LabError.BALANCE_DUE, v.due().toPlainString());
    }
    if (secret && !in.counselled()) {
      throw new BusinessRuleException(LabError.COUNSELLING);
    }
    if (secret && in.to() != HandTo.SELF && !in.authorised()) {
      throw new BusinessRuleException(LabError.AUTHORISATION);
    }
    String name =
        in.to() == HandTo.SELF
            ? patients.byId(v.patientId()).map(PatientRef::fullName).orElse("Patient")
            : LabResults.tidy(in.name(), 120);
    if (name == null) {
      throw new BusinessRuleException(LabError.HAND_TO_NAME);
    }
    store.handOver(
        visitId,
        in.to().name(),
        name,
        secret ? in.counselled() : null,
        secret && in.to() != HandTo.SELF ? in.authorised() : null,
        LocalDateTime.now(clock),
        currentUser.id());
    audit.record(
        "LAB_REPORT_HANDED_OVER",
        "LAB_VISIT",
        Long.toString(visitId),
        Map.of("sid", v.sid(), "to", in.to().name()));
    return entry.visit(visitId);
  }

  private void seen(VisitRow v, String action, boolean confidential, LocalDateTime asOf) {
    Map<String, Object> details = new LinkedHashMap<>();
    details.put("sid", v.sid());
    details.put("confidential", confidential);
    if (asOf != null) {
      details.put("supersededAsOf", asOf.toString());
    }
    audit.record(action, "LAB_VISIT", Long.toString(v.id()), details);
  }

  private static Report locked(VisitRow v) {
    return new Report(
        v.id(), v.sid(), true, false, true, 0, null, null, null, null, null, null, null, null, null,
        null, null, List.of(), List.of());
  }

  private Map<Long, String> names(
      Map<Long, ResultSet> sets,
      Map<Long, List<Amendment>> amendments,
      Map<Long, List<Call>> calls) {
    Set<Long> ids = new HashSet<>();
    sets.values().forEach(s -> ids.add(s.enteredBy()));
    amendments.values().forEach(l -> l.forEach(a -> ids.add(a.by())));
    calls.values().forEach(l -> l.forEach(c -> ids.add(c.by())));
    return signing.names(ids);
  }

  /** What the report was signed with; before signing, the test as the list has it now. */
  private static Head head(ResultSet set, Format f) {
    if (set != null && set.head() != null) {
      return set.head();
    }
    return head(f);
  }

  static Head head(Format f) {
    return f == null
        ? new Head(null, "Lab test", null, null, null, null)
        : new Head(f.code(), f.name(), f.department(), f.sampleType(), f.method(), f.note());
  }

  private boolean labStaff() {
    return currentUser.has("lab.work") || currentUser.has(LabSigning.VERIFY);
  }

  private static boolean confidential(List<TestRow> tests, Map<Long, Format> formats) {
    return tests.stream()
        .map(r -> formats.get(r.tariffId()))
        .anyMatch(f -> f != null && f.confidential());
  }

  private Map<Long, Format> formats(List<TestRow> rows) {
    return catalog.formats(rows.stream().map(TestRow::tariffId).distinct().toList()).stream()
        .collect(Collectors.toMap(Format::tariffId, Function.identity()));
  }

  /** The hospital doctor, or the outside doctor named on the bill. */
  private String doctorOf(VisitRow v) {
    return v.doctorId() == null ? v.outsideDoctor() : doctor(v.doctorId());
  }

  private String doctor(Long id) {
    return id == null ? null : doctors.doctor(id).map(DoctorCatalog.DoctorRef::name).orElse(null);
  }

  private static List<TestRow> live(List<TestRow> tests) {
    return tests.stream()
        .filter(t -> !"CANCELLED".equals(t.itemStatus()))
        .sorted(Comparator.comparingLong(TestRow::orderItemId))
        .toList();
  }

  private static List<Long> ids(String csv) {
    return csv == null ? List.of() : Arrays.stream(csv.split(",")).map(Long::valueOf).toList();
  }
}
