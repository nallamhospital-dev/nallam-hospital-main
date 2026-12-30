package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.domain.LabDeskRules;
import com.nallam.hms.common.lab.domain.LabError;
import com.nallam.hms.common.lab.domain.LabResultRules;
import com.nallam.hms.common.lab.domain.LabResultRules.Applied;
import com.nallam.hms.common.lab.domain.LabVerifyRules;
import com.nallam.hms.common.lab.domain.LabVerifyRules.Block;
import com.nallam.hms.common.lab.domain.LabVerifyRules.Policy;
import com.nallam.hms.common.lab.infrastructure.LabReportStore;
import com.nallam.hms.common.lab.infrastructure.LabResultStore;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Call;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Change;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.ResultSet;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.TestRow;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.TubeRef;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Value;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.VisitFacts;
import com.nallam.hms.masters.api.LabTestCatalog;
import com.nallam.hms.masters.api.LabTestCatalog.Format;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.Signatories.Signatory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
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

/**
 * Receiving, rejecting and entering results (docs/modules/07-lab-part2.md slice L2b; LR-4, LR-5,
 * LR-13, LR-14, LR-24, LR-29).
 */
@Service
public class LabResults {

  /** Stands in for the values of a confidential test in the audit log, which others may read. */
  static final String CONFIDENTIAL = "confidential";

  private static final int MAX_REASON = 200;
  private static final int MAX_REJECT_REASON = 120;
  private static final Set<String> REJECT_TO = Set.of("LAB", "RECEPTION");
  private static final Set<String> CRITICAL_TO = Set.of("LAB", "SUPER_ADMIN");
  private static final Logger log = LoggerFactory.getLogger(LabResults.class);

  public record Row(
      String name,
      String kind,
      String unit,
      BigDecimal low,
      BigDecimal high,
      BigDecimal critLow,
      BigDecimal critHigh,
      String range,
      String expected,
      String value,
      String flag,
      String previous) {}

  public record Correction(
      String name, String from, String to, String reason, LocalDateTime at, String by) {}

  /**
   * One test of the visit on the patient screen. {@code hidden}: a confidential test (LR-26) seen
   * by someone outside the lab, so its values, flags and corrections are left out.
   */
  public record Test(
      long orderItemId,
      String code,
      String name,
      String tubeCode,
      boolean hidden,
      boolean collected,
      boolean received,
      String status,
      List<Row> rows,
      Long enteredBy,
      LocalDateTime enteredAt,
      boolean critical,
      int version,
      List<Correction> corrections,
      String enteredByName,
      Block block,
      boolean callNeeded,
      List<CallLine> calls,
      String reportNo,
      LocalDateTime verifiedAt,
      String signer,
      List<Amended> amendments) {}

  public record Amended(int no, String reason, String changes, String by, LocalDateTime at) {}

  /** One try to phone a critical value to the doctor (LR-28). */
  public record CallLine(
      String toName,
      String toRole,
      String outcome,
      boolean readBack,
      String note,
      String values,
      String by,
      LocalDateTime at) {}

  public record Visit(
      long id,
      String sid,
      long patientId,
      String patientName,
      String uhid,
      String gender,
      String ageText,
      Boolean pregnant,
      List<Test> tests,
      String signAs,
      List<String> verifiers,
      boolean canAmend,
      boolean confidential,
      LocalDateTime handedOverAt,
      String handedToName,
      List<SentLine> sent,
      boolean recollect) {}

  /** One WhatsApp message; {@code old}: this person still has the version before an amendment. */
  public record SentLine(
      String kind, String toName, String mobile, String by, LocalDateTime at, boolean old) {}

  private final LabResultStore store;
  private final LabReportStore reports;
  private final LabKits kits;
  private final LabTestCatalog catalog;
  private final PatientDirectory patients;
  private final NotificationService notifications;
  private final LabSigning signing;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  LabResults(
      LabResultStore store,
      LabReportStore reports,
      LabKits kits,
      LabTestCatalog catalog,
      PatientDirectory patients,
      NotificationService notifications,
      LabSigning signing,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.reports = reports;
    this.kits = kits;
    this.catalog = catalog;
    this.patients = patients;
    this.notifications = notifications;
    this.signing = signing;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  /** Accessioning by scan; a second scan changes nothing. */
  @Transactional
  public Visit receive(String scanned) {
    TubeRef t = tube(scanned);
    if (t.collectedAt() == null) {
      throw new ConflictException(LabError.NOT_COLLECTED, t.code());
    }
    if (store.receive(t.sampleId(), LocalDateTime.now(clock), currentUser.id())) {
      audit.record(
          "LAB_TUBE_RECEIVED", "LAB_VISIT", Long.toString(t.visitId()), Map.of("tube", t.code()));
      log.info("Lab tube received visitId={} tube={}", t.visitId(), t.code());
    }
    return visit(t.visitId());
  }

  /** LR-13: back to collection, results cleared, lab and reception told. */
  @Transactional
  public Visit reject(String scanned, String reasonText) {
    TubeRef t = tube(scanned);
    String reason = tidy(reasonText, MAX_REJECT_REASON);
    if (reason == null) {
      throw new BusinessRuleException(LabError.REJECT_REASON);
    }
    if (t.collectedAt() == null) {
      throw new ConflictException(LabError.NOT_COLLECTED, t.code());
    }
    store.lockForWork(t.visitId());
    VisitFacts v = store.visit(t.visitId()).orElseThrow(NotFoundException::new);
    if (store.anyReleased(t.sampleId())) {
      throw new ConflictException(LabError.RELEASED, "A test in tube " + t.code());
    }
    store.reject(t.sampleId(), t.visitId(), reason, LocalDateTime.now(clock), currentUser.id());
    kits.rejected(t.sampleId());
    audit.record(
        "LAB_TUBE_REJECTED",
        "LAB_VISIT",
        Long.toString(t.visitId()),
        Map.of("tube", t.code(), "reason", reason));
    notifications.send(
        new Notice(
            "LAB_SAMPLE_REJECTED",
            Notice.Severity.WARNING,
            "Sample rejected — recollect",
            "SID " + v.sid() + ", tube " + t.code() + ": " + reason,
            REJECT_TO,
            null,
            "LAB_VISIT",
            Long.toString(t.visitId()),
            currentUser.id()));
    if (!store.anyToVerify(t.visitId())) {
      notifications.close(LabVerification.TO_SIGN, Long.toString(t.visitId()));
    }
    log.info("Lab tube rejected visitId={} tube={}", t.visitId(), t.code());
    return visit(t.visitId());
  }

  @Transactional(readOnly = true)
  public Visit visit(long visitId) {
    VisitFacts v = store.visit(visitId).orElseThrow(NotFoundException::new);
    PatientRef p = patients.byId(v.patientId()).orElse(null);
    List<TestRow> rows = store.tests(visitId);
    List<Long> ids = rows.stream().map(TestRow::orderItemId).toList();
    Map<Long, ResultSet> sets = store.sets(ids);
    Map<Long, List<Value>> values = store.values(ids);
    Map<Long, List<Change>> history = store.history(ids);
    Map<Long, List<Call>> calls = store.calls(ids);
    Map<Long, Format> formats = formats(rows);
    Policy policy = signing.policy();
    LabReportStore.VisitRow visitRow = reports.visit(visitId).orElseThrow(NotFoundException::new);
    Map<Long, List<LabReportStore.Amendment>> amendments = reports.amendments(ids);
    List<LabReportStore.Delivery> sent = reports.deliveries(visitId);
    boolean mayVerify = currentUser.has(LabSigning.VERIFY);
    Optional<Signatory> me = signing.signatory(currentUser.id());
    boolean signatory = me.isPresent();
    Map<Long, String> names = names(sets, history, calls, amendments);
    boolean labStaff = currentUser.has("lab.work") || currentUser.has("lab.verify");
    List<Test> tests = new ArrayList<>();
    for (TestRow r : rows) {
      Format f = formats.get(r.tariffId());
      ResultSet set = sets.get(r.orderItemId());
      if (f != null && f.confidential() && !labStaff) {
        tests.add(
            new Test(
                r.orderItemId(),
                f.code(),
                f.name(),
                r.tubeCode(),
                true,
                r.collectedAt() != null,
                r.receivedAt() != null,
                status(r, set),
                List.of(),
                null,
                null,
                false,
                0,
                List.of(),
                null,
                Block.NOT_SIGNATORY,
                false,
                List.of(),
                set == null ? null : set.reportNo(),
                set == null ? null : set.verifiedAt(),
                null,
                List.of()));
        continue;
      }
      List<Applied> applied =
          set != null ? set.format() : applied(f, p, collectionDay(r), v.pregnant());
      Map<String, String> now = byName(values.getOrDefault(r.orderItemId(), List.of()));
      Map<String, String> flags = flags(values.getOrDefault(r.orderItemId(), List.of()));
      Map<String, String> before = previous(v.patientId(), r);
      tests.add(
          new Test(
              r.orderItemId(),
              f == null ? null : f.code(),
              f == null ? "Test " + r.tariffId() : f.name(),
              r.tubeCode(),
              false,
              r.collectedAt() != null,
              r.receivedAt() != null,
              status(r, set),
              applied.stream()
                  .map(
                      a ->
                          new Row(
                              a.name(),
                              a.kind(),
                              a.unit(),
                              a.low(),
                              a.high(),
                              a.critLow(),
                              a.critHigh(),
                              LabResultRules.rangeText(a),
                              a.expected(),
                              now.get(a.name()),
                              flags.getOrDefault(a.name(), ""),
                              before.get(a.name())))
                  .toList(),
              set == null ? null : set.enteredBy(),
              set == null ? null : set.enteredAt(),
              set != null && set.critical(),
              set == null ? 0 : set.version(),
              history.getOrDefault(r.orderItemId(), List.of()).stream()
                  .map(
                      c ->
                          new Correction(
                              c.name(),
                              c.oldValue(),
                              c.newValue(),
                              c.reason(),
                              c.at(),
                              names.get(c.by())))
                  .toList(),
              set == null ? null : names.get(set.enteredBy()),
              block(policy, r, set, history, calls, mayVerify, signatory),
              set != null
                  && LabVerifyRules.callNeeded(
                      policy, set.critical(), informed(set, calls.get(r.orderItemId()))),
              calls.getOrDefault(r.orderItemId(), List.of()).stream()
                  .map(
                      c ->
                          new CallLine(
                              c.toName(),
                              c.toRole(),
                              c.outcome(),
                              c.readBack(),
                              c.note(),
                              c.criticalValues(),
                              names.get(c.by()),
                              c.at()))
                  .toList(),
              set == null ? null : set.reportNo(),
              set == null ? null : set.verifiedAt(),
              set == null ? null : signer(set),
              amendments.getOrDefault(r.orderItemId(), List.of()).stream()
                  .map(
                      a ->
                          new Amended(
                              a.no(),
                              a.reason(),
                              a.changes().stream()
                                  .map(c -> c.name() + " " + c.from() + " → " + c.to())
                                  .collect(Collectors.joining(", ")),
                              names.get(a.by()),
                              a.at()))
                  .toList()));
    }
    return new Visit(
        v.id(),
        v.sid(),
        v.patientId(),
        p == null ? "Unknown patient" : p.fullName(),
        p == null ? null : p.uhid(),
        p == null ? null : p.gender(),
        p == null ? null : p.ageText(),
        v.pregnant(),
        tests,
        mayVerify
            ? me.map(s -> s.name() + " — " + s.qualification() + ", Reg. No. " + s.councilRegNo())
                .orElse(null)
            : null,
        List.copyOf(signing.verifiers().values()),
        mayVerify && (signatory || !policy.signatoryOnly()),
        formats.values().stream().anyMatch(Format::confidential),
        visitRow.handedOverAt(),
        visitRow.handedToName(),
        LabMessages.lines(
            sent,
            sets.values().stream()
                .map(ResultSet::amendedAt)
                .filter(java.util.Objects::nonNull)
                .max(java.util.Comparator.naturalOrder())
                .orElse(null),
            signing.names(
                sent.stream().map(LabReportStore.Delivery::by).collect(Collectors.toSet()))),
        !reports.toRecollect(visitId).isEmpty());
  }

  /** LR-28: told and read back after the present critical values were entered. */
  static boolean informed(ResultSet set, List<Call> calls) {
    return calls != null
        && set.criticalSince() != null
        && calls.stream()
            .anyMatch(c -> "INFORMED".equals(c.outcome()) && c.at().isAfter(set.criticalSince()));
  }

  /** LR-23: entering or correcting these results both count as "my own entry". */
  static boolean mine(ResultSet set, List<Change> history, long userId) {
    return set.enteredBy() == userId
        || (history != null
            && history.stream()
                .anyMatch(c -> c.by() == userId && !c.at().isBefore(set.enteredAt())));
  }

  private Block block(
      Policy policy,
      TestRow r,
      ResultSet set,
      Map<Long, List<Change>> history,
      Map<Long, List<Call>> calls,
      boolean mayVerify,
      boolean signatory) {
    if (set != null && set.verifiedAt() != null) {
      return Block.NONE;
    }
    return LabVerifyRules.block(
        policy,
        new LabVerifyRules.Facts(
            set != null,
            mayVerify,
            signatory,
            set != null && mine(set, history.get(r.orderItemId()), currentUser.id()),
            set != null && set.critical(),
            set != null && informed(set, calls.get(r.orderItemId()))));
  }

  private Map<Long, String> names(
      Map<Long, ResultSet> sets,
      Map<Long, List<Change>> history,
      Map<Long, List<Call>> calls,
      Map<Long, List<LabReportStore.Amendment>> amendments) {
    Set<Long> ids = new java.util.HashSet<>();
    amendments.values().forEach(l -> l.forEach(a -> ids.add(a.by())));
    sets.values().forEach(s -> ids.add(s.enteredBy()));
    history.values().forEach(l -> l.forEach(c -> ids.add(c.by())));
    calls.values().forEach(l -> l.forEach(c -> ids.add(c.by())));
    return signing.names(ids);
  }

  static String signer(ResultSet s) {
    if (s.signerName() == null) {
      return null;
    }
    return s.signerName()
        + (s.signerQualification() == null ? "" : " — " + s.signerQualification())
        + (s.signerRegNo() == null ? "" : ", Reg. No. " + s.signerRegNo());
  }

  /** Each doctor who may sign, except the person who entered; one open notice per visit. */
  private void askToSign(VisitFacts v) {
    boolean already =
        store
                .sets(store.tests(v.id()).stream().map(TestRow::orderItemId).toList())
                .values()
                .stream()
                .filter(s -> s.verifiedAt() == null)
                .count()
            > 1;
    if (already) {
      return;
    }
    for (Long doctor : signing.verifiers().keySet()) {
      if (doctor == currentUser.id()) {
        continue;
      }
      notifications.send(
          new Notice(
              LabVerification.TO_SIGN,
              Notice.Severity.INFO,
              "Results to verify — SID " + v.sid(),
              "Lab results wait for your check and signature.",
              Set.of(),
              doctor,
              "LAB_VISIT",
              Long.toString(v.id()),
              currentUser.id()));
    }
  }

  /**
   * Saves every row of one test (LR-4, LR-5). Changing a saved value needs a reason and keeps the
   * old one (LR-24); a critical value alerts the lab and the owner (LR-14).
   */
  @Transactional
  public Visit save(long orderItemId, int version, Map<String, String> input, String reasonText) {
    long visitId = visitOfItem(orderItemId);
    if (LabDeskRules.billGoing(store.lockForWork(visitId))) {
      throw new ConflictException(LabError.BILL_GOING);
    }
    TestRow r =
        store.tests(visitId).stream()
            .filter(t -> t.orderItemId() == orderItemId)
            .findFirst()
            .orElseThrow(NotFoundException::new);
    VisitFacts v = store.visit(visitId).orElseThrow(NotFoundException::new);
    if (!v.open() || "CANCELLED".equals(r.itemStatus())) {
      throw new NotFoundException();
    }
    if (r.receivedAt() == null || !store.receivedNow(r.sampleId())) {
      throw new ConflictException(LabError.NOT_RECEIVED, r.tubeCode());
    }
    Format test = formats(List.of(r)).get(r.tariffId());
    ResultSet set = store.sets(List.of(orderItemId)).get(orderItemId);
    if ("COMPLETED".equals(r.itemStatus()) || (set != null && set.verifiedAt() != null)) {
      throw new ConflictException(LabError.RELEASED, r.tubeCode());
    }
    List<Applied> format =
        set != null
            ? set.format()
            : applied(
                test, patients.byId(v.patientId()).orElse(null), collectionDay(r), v.pregnant());
    if (format.isEmpty()) {
      throw new BusinessRuleException(LabError.NOT_SET_UP);
    }
    boolean secret = test != null && test.confidential();
    Checked checked = check(format, input);
    List<Value> values = checked.values();
    Map<String, BigDecimal> numbers = checked.numbers();
    boolean critical = checked.critical();
    LocalDateTime now = LocalDateTime.now(clock);
    long by = currentUser.id();
    Map<String, String> after = byName(values);
    if (set == null) {
      if (!store.insertSet(orderItemId, v.id(), r.sampleId(), format, now, by, critical)) {
        throw new ConflictException(LabError.CHANGED);
      }
      store.replaceValues(orderItemId, values, numbers);
      audit.record(
          "LAB_RESULTS_ENTERED",
          "LAB_ORDER",
          Long.toString(orderItemId),
          Map.of("sid", v.sid(), "values", secret ? CONFIDENTIAL : after));
      if (critical) {
        alertCritical(v, values);
      }
      askToSign(v);
      log.info("Lab results entered orderItemId={} critical={}", orderItemId, critical);
      return visit(v.id());
    }
    Map<String, String> before = byName(store.values(List.of(orderItemId)).get(orderItemId));
    List<String> changes = LabResultRules.changes(format, before, after);
    if (changes.isEmpty()) {
      return visit(v.id());
    }
    String reason = tidy(reasonText, MAX_REASON);
    if (reason == null) {
      throw new BusinessRuleException(LabError.REASON);
    }
    Map<String, String> beforeFlags = flags(store.values(List.of(orderItemId)).get(orderItemId));
    boolean criticalChanged =
        values.stream()
            .anyMatch(
                x ->
                    !x.value().equals(before.get(x.name()))
                        && (LabResultRules.critical(x.flag())
                            || LabResultRules.critical(beforeFlags.get(x.name()))));
    LocalDateTime since = critical ? (criticalChanged ? now : set.criticalSince()) : null;
    if (!store.updateSet(orderItemId, version, critical, since)) {
      throw new ConflictException(LabError.CHANGED);
    }
    for (Value x : values) {
      String old = before.get(x.name());
      if (old != null && !old.equals(x.value())) {
        store.addHistory(orderItemId, new Change(x.name(), old, x.value(), reason, by, now));
      }
    }
    store.replaceValues(orderItemId, values, numbers);
    audit.record(
        "LAB_RESULTS_CORRECTED",
        "LAB_ORDER",
        Long.toString(orderItemId),
        Map.of("sid", v.sid(), "changes", secret ? CONFIDENTIAL : changes, "reason", reason));
    if (critical && criticalChanged) {
      alertCritical(v, values);
    }
    return visit(v.id());
  }

  /** Billing's answer can change until release; the ranges are chosen again (source §38.6). */
  @Transactional
  public Visit pregnancy(long visitId, Boolean pregnant) {
    VisitFacts v = store.visit(visitId).orElseThrow(NotFoundException::new);
    PatientRef p = patients.byId(v.patientId()).orElse(null);
    if (Boolean.TRUE.equals(pregnant) && (p == null || !"F".equals(p.gender()))) {
      throw new BusinessRuleException(LabError.PREGNANCY_SEX);
    }
    store.lockForWork(visitId);
    store.setPregnant(visitId, pregnant);
    List<TestRow> rows = store.tests(visitId);
    Map<Long, ResultSet> sets = store.sets(rows.stream().map(TestRow::orderItemId).toList());
    Map<Long, Format> formats = formats(rows);
    for (TestRow r : rows) {
      ResultSet set = sets.get(r.orderItemId());
      if (set == null || set.verifiedAt() != null) {
        continue;
      }
      List<Applied> format = applied(formats.get(r.tariffId()), p, collectionDay(r), pregnant);
      if (!LabResultRules.sameRows(set.format(), format)) {
        continue; // the test was edited since: its frozen rows still hold the saved values
      }
      List<Value> old = store.values(List.of(r.orderItemId())).get(r.orderItemId());
      Map<String, String> was = byName(old == null ? List.of() : old);
      List<Value> values = new ArrayList<>();
      Map<String, BigDecimal> numbers = new HashMap<>();
      int order = 0;
      for (Applied a : format) {
        String value = was.get(a.name());
        if (LabResultRules.isNumeric(a)) {
          numbers.put(a.name(), LabResultRules.number(a, value));
        }
        values.add(new Value(order++, a.name(), value, LabResultRules.flag(a, value)));
      }
      boolean critical = values.stream().anyMatch(x -> LabResultRules.critical(x.flag()));
      Set<String> wasCritical = criticalRows(old);
      boolean news =
          values.stream()
              .anyMatch(x -> LabResultRules.critical(x.flag()) && !wasCritical.contains(x.name()));
      LocalDateTime since =
          !critical ? null : news ? LocalDateTime.now(clock) : set.criticalSince();
      if (!store.updateSet(r.orderItemId(), set.version(), critical, since)) {
        throw new ConflictException(LabError.CHANGED);
      }
      store.updateFormat(r.orderItemId(), format);
      store.replaceValues(r.orderItemId(), values, numbers);
      if (news) {
        alertCritical(v, values);
      }
    }
    audit.record(
        "LAB_PREGNANCY_SET",
        "LAB_VISIT",
        Long.toString(visitId),
        Map.of("pregnant", String.valueOf(pregnant)));
    return visit(visitId);
  }

  /** Every row of a test with a valid value and its flag. */
  record Checked(List<Value> values, Map<String, BigDecimal> numbers, boolean critical) {}

  static Checked check(List<Applied> format, Map<String, String> input) {
    Set<String> names = format.stream().map(Applied::name).collect(Collectors.toSet());
    if (input == null || !names.containsAll(input.keySet())) {
      throw new BusinessRuleException(LabError.RESULT_ROWS);
    }
    List<Value> values = new ArrayList<>();
    Map<String, BigDecimal> numbers = new HashMap<>();
    int order = 0;
    for (Applied a : format) {
      String value = LabResultRules.clean(a, input.get(a.name()));
      if (LabResultRules.isNumeric(a)) {
        numbers.put(a.name(), LabResultRules.number(a, value));
      }
      values.add(new Value(order++, a.name(), value, LabResultRules.flag(a, value)));
    }
    return new Checked(
        values, numbers, values.stream().anyMatch(x -> LabResultRules.critical(x.flag())));
  }

  void alertCritical(VisitFacts v, List<Value> values) {
    String which =
        values.stream()
            .filter(x -> LabResultRules.critical(x.flag()))
            .map(x -> x.name() + " " + x.value() + " (" + x.flag() + ")")
            .collect(Collectors.joining(", "));
    notifications.send(
        new Notice(
            "LAB_CRITICAL",
            Notice.Severity.CRITICAL,
            "Critical result — SID " + v.sid(),
            which + ". Inform the doctor now.",
            CRITICAL_TO,
            null,
            "LAB_VISIT",
            Long.toString(v.id()),
            currentUser.id()));
  }

  private long visitOfItem(long orderItemId) {
    return store.visitOfItem(orderItemId).orElseThrow(NotFoundException::new);
  }

  private Map<Long, Format> formats(List<TestRow> rows) {
    return catalog.formats(rows.stream().map(TestRow::tariffId).distinct().toList()).stream()
        .collect(Collectors.toMap(Format::tariffId, Function.identity()));
  }

  private static List<Applied> applied(Format f, PatientRef p, LocalDate day, Boolean pregnant) {
    if (f == null) {
      return List.of();
    }
    Integer age = p == null ? null : LabResultRules.ageDays(p.dob(), day);
    String sex = p == null ? null : p.gender();
    return f.parameters().stream().map(x -> LabResultRules.apply(x, sex, age, pregnant)).toList();
  }

  private LocalDate collectionDay(TestRow r) {
    return (r.collectedAt() == null ? LocalDateTime.now(clock) : r.collectedAt()).toLocalDate();
  }

  private Map<String, String> previous(long patientId, TestRow r) {
    return store
        .previous(patientId, r.tariffId(), r.orderItemId())
        .map(id -> byName(store.values(List.of(id)).getOrDefault(id, List.of())))
        .orElse(Map.of());
  }

  private static String status(TestRow r, ResultSet set) {
    if ("CANCELLED".equals(r.itemStatus())) {
      return "CANCELLED";
    }
    if ("COMPLETED".equals(r.itemStatus())) {
      return "COMPLETED";
    }
    if (set != null) {
      return "RESULTED";
    }
    return r.collectedAt() == null ? "READY" : "SAMPLE_COLLECTED";
  }

  private TubeRef tube(String scanned) {
    String code = scanned == null ? "" : scanned.strip();
    return store.tube(code).orElseThrow(NotFoundException::new);
  }

  private static Map<String, String> byName(List<Value> values) {
    Map<String, String> m = new LinkedHashMap<>();
    if (values != null) {
      values.forEach(x -> m.put(x.name(), x.value()));
    }
    return m;
  }

  private static Set<String> criticalRows(List<Value> values) {
    return values == null
        ? Set.of()
        : values.stream()
            .filter(x -> LabResultRules.critical(x.flag()))
            .map(Value::name)
            .collect(Collectors.toSet());
  }

  private static Map<String, String> flags(List<Value> values) {
    Map<String, String> m = new HashMap<>();
    if (values != null) {
      values.forEach(x -> m.put(x.name(), x.flag()));
    }
    return m;
  }

  static String tidy(String text, int max) {
    if (text == null || text.isBlank()) {
      return null;
    }
    String t = text.strip().replaceAll("\\s+", " ");
    return t.length() > max ? t.substring(0, max) : t;
  }
}
