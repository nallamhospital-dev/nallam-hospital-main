package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.domain.LabError;
import com.nallam.hms.common.lab.domain.LabMessageRules;
import com.nallam.hms.common.lab.infrastructure.LabReportStore;
import com.nallam.hms.common.lab.infrastructure.LabReportStore.Delivery;
import com.nallam.hms.common.lab.infrastructure.LabReportStore.VisitRow;
import com.nallam.hms.common.lab.infrastructure.LabResultStore;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.ResultSet;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.TestRow;
import com.nallam.hms.masters.api.DoctorCatalog;
import com.nallam.hms.masters.api.LabTestCatalog;
import com.nallam.hms.masters.api.LabTestCatalog.Format;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Telling patients and doctors by WhatsApp, click to send (slice L3b, LR-15): the server checks the
 * rules, writes the log and gives the link; a member of staff presses Send in WhatsApp. The message
 * never holds a result, and nothing about a confidential test is ever sent (LR-26).
 */
@Service
public class LabMessages {

  private static final int DEFAULT_KEEP_DAYS = 15;

  public enum Kind {
    /** To the patient: the report is ready, or has been corrected. */
    REPORT,
    DOCTOR,
    /** To the patient: the sample was rejected, please come again. */
    RECOLLECT
  }

  /** {@code toName} and {@code mobile} are typed for a doctor only. */
  public record Ask(Kind kind, String toName, String mobile) {}

  public record Sent(String link, LabResults.Visit visit) {}

  /** What the send dialog can fill in for the doctor. */
  public record DoctorContact(String name, String mobile) {}

  private final LabReportStore store;
  private final LabResultStore results;
  private final LabResults entry;
  private final LabSigning settings;
  private final LabTestCatalog catalog;
  private final PatientDirectory patients;
  private final DoctorCatalog doctors;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  LabMessages(
      LabReportStore store,
      LabResultStore results,
      LabResults entry,
      LabSigning settings,
      LabTestCatalog catalog,
      PatientDirectory patients,
      DoctorCatalog doctors,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.results = results;
    this.entry = entry;
    this.settings = settings;
    this.catalog = catalog;
    this.patients = patients;
    this.doctors = doctors;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public DoctorContact doctor(long visitId) {
    VisitRow v = store.visit(visitId).orElseThrow(NotFoundException::new);
    if (v.doctorId() == null) {
      return new DoctorContact(v.outsideDoctor(), null);
    }
    return new DoctorContact(
        doctors.doctor(v.doctorId()).map(DoctorCatalog.DoctorRef::name).orElse(null),
        doctors.phone(v.doctorId()).flatMap(LabMessageRules::mobile).orElse(null));
  }

  @Transactional
  public Sent send(long visitId, Ask ask) {
    results.lockForWork(visitId);
    VisitRow v = store.visit(visitId).orElseThrow(NotFoundException::new);
    List<TestRow> tests =
        results.tests(visitId).stream().filter(t -> !"CANCELLED".equals(t.itemStatus())).toList();
    if (!v.open() || tests.isEmpty()) {
      throw new NotFoundException();
    }
    List<Format> formats =
        catalog.formats(tests.stream().map(TestRow::tariffId).distinct().toList());
    if (formats.stream().anyMatch(Format::confidential)) {
      throw new ConflictException(LabError.NEVER_SENT);
    }
    PatientRef p = patients.byId(v.patientId()).orElseThrow(NotFoundException::new);
    Map<Long, ResultSet> sets = results.sets(tests.stream().map(TestRow::orderItemId).toList());
    List<String> names;
    if (ask.kind() == Kind.RECOLLECT) {
      names = store.toRecollect(visitId);
      if (names.isEmpty()) {
        throw new ConflictException(LabError.NOTHING_TO_RECOLLECT);
      }
    } else {
      if (tests.stream()
          .map(t -> sets.get(t.orderItemId()))
          .anyMatch(s -> s == null || s.verifiedAt() == null)) {
        throw new ConflictException(LabError.REPORT_NOT_READY);
      }
      names = formats.stream().map(Format::name).toList();
    }
    boolean toDoctor = ask.kind() == Kind.DOCTOR;
    if (!toDoctor && !p.whatsappConsent()) {
      throw new ConflictException(LabError.NO_CONSENT);
    }
    String toName = toDoctor ? LabResults.tidy(ask.toName(), 120) : p.fullName();
    if (toName == null) {
      throw new BusinessRuleException(LabError.DOCTOR_NAME);
    }
    String mobile =
        LabMessageRules.mobile(toDoctor ? ask.mobile() : p.mobile())
            .orElseThrow(() -> new BusinessRuleException(LabError.BAD_MOBILE));
    boolean amended = sets.values().stream().map(ResultSet::amendedAt).anyMatch(Objects::nonNull);
    String kind =
        switch (ask.kind()) {
          case DOCTOR -> "DOCTOR";
          case RECOLLECT -> "RECOLLECT";
          case REPORT -> amended ? "AMENDED" : "READY";
        };
    Map<String, String> holes = new HashMap<>();
    holes.put("name", p.fullName());
    holes.put("doctor", toName);
    holes.put("sid", v.sid());
    holes.put("tests", String.join(", ", names));
    holes.put("hospital", settings.text("hospital.name"));
    holes.put("phone", settings.text("hospital.phone"));
    holes.put("days", Integer.toString(settings.number("lab.reportKeepDays", DEFAULT_KEEP_DAYS)));
    String text = LabMessageRules.fill(template(kind, amended), holes);
    store.addDelivery(
        new Delivery(visitId, kind, toName, mobile, LocalDateTime.now(clock), currentUser.id()));
    audit.record(
        "MESSAGE_WHATSAPP",
        "LAB_VISIT",
        Long.toString(visitId),
        Map.of("sid", v.sid(), "kind", kind, "numberEndsWith", mobile.substring(6)));
    return new Sent(LabMessageRules.link(mobile, text), entry.visit(visitId));
  }

  private String template(String kind, boolean amended) {
    String key =
        switch (kind) {
          case "AMENDED" -> "lab.msgAmended";
          case "DOCTOR" -> amended ? "lab.msgDoctorAmended" : "lab.msgDoctor";
          case "RECOLLECT" -> "lab.msgRecollect";
          default -> "lab.msgReady";
        };
    String t = settings.text(key);
    if (t == null) {
      throw new IllegalStateException("Setting missing: " + key);
    }
    return t;
  }

  /** Who holds what: a message before the last amendment counts as an old copy. */
  static List<LabResults.SentLine> lines(
      List<Delivery> deliveries, LocalDateTime lastAmended, Map<Long, String> names) {
    return deliveries.stream()
        .map(
            d ->
                new LabResults.SentLine(
                    d.kind(),
                    d.toName(),
                    d.recipient(),
                    names.get(d.by()),
                    d.at(),
                    lastAmended != null
                        && !"RECOLLECT".equals(d.kind())
                        && d.at().isBefore(lastAmended)
                        && deliveries.stream()
                            .noneMatch(
                                x ->
                                    x.recipient().equals(d.recipient())
                                        && !x.at().isBefore(lastAmended))))
        .collect(Collectors.toList());
  }
}
