package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.api.LabVisits;
import com.nallam.hms.common.lab.domain.LabError;
import com.nallam.hms.common.lab.domain.LabVisitRules;
import com.nallam.hms.common.lab.infrastructure.LabVisitStore;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import com.nallam.hms.masters.api.LabTestCatalog;
import com.nallam.hms.masters.api.LabTestCatalog.LabTestRef;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.files.FileStore;
import com.nallam.hms.platform.api.files.FileType;
import com.nallam.hms.platform.api.files.StoredFile;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link LabVisits}, plus the counter's own steps: prescription file and late consent (B-8). */
@Service
public class LabVisitDesk implements LabVisits {

  /** Tokens are "L-009", so they are never mixed up with a doctor's OP tokens. */
  private static final String TOKEN_SCOPE = "L";

  private static final int DEFAULT_KEEP_DAYS = 15;
  private static final int MAX_NOTES = 300;
  private static final int MAX_NAME = 100;
  private static final Logger log = LoggerFactory.getLogger(LabVisitDesk.class);

  public record Prescription(long fileId, String name) {}

  private final LabVisitStore store;
  private final LabTestCatalog tests;
  private final PatientDirectory patients;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final SettingsReader settings;
  private final FileStore files;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  LabVisitDesk(
      LabVisitStore store,
      LabTestCatalog tests,
      PatientDirectory patients,
      NumberService numbers,
      BusinessDateService businessDate,
      SettingsReader settings,
      FileStore files,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.tests = tests;
    this.patients = patients;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.settings = settings;
    this.files = files;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void check(long patientId, CameBy cameBy, Request request, Collection<Long> labTariffIds) {
    LabVisitRules.check(cameBy, request, details(labTariffIds).values());
    if (request != null
        && request.prescriptionFileId() != null
        && !store.isPrescriptionOf(request.prescriptionFileId(), patientId)) {
      throw new BusinessRuleException(LabError.PRESCRIPTION_GONE);
    }
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void open(long billId, long patientId, CameBy cameBy, Long doctorId, Request request) {
    List<LabVisitStore.Item> items = store.labItems(billId);
    if (items.isEmpty()) {
      return;
    }
    Map<Long, LabTestRef> refs = details(items.stream().map(LabVisitStore.Item::tariffId).toList());
    PatientRef patient =
        patients
            .byId(patientId)
            .orElseThrow(() -> new BusinessRuleException(LabError.UNKNOWN_PATIENT));
    LocalDate day = businessDate.today();
    LocalDateTime now = LocalDateTime.now(clock);
    String sid = numbers.next(NumberKey.LAB_SID, day);
    int hours = refs.values().stream().mapToInt(LabTestRef::tatHours).max().orElse(0);
    boolean consentNeeded = refs.values().stream().anyMatch(LabTestRef::consentRequired);
    Consent consent = consentNeeded && request != null ? request.consent() : null;
    long id =
        store.insert(
            new LabVisitStore.NewVisit(
                sid,
                numbers.next(NumberKey.LAB_TOKEN, day, TOKEN_SCOPE),
                billId,
                patientId,
                cameBy,
                doctorId,
                request == null || request.priority() == null
                    ? Priority.ROUTINE
                    : request.priority(),
                request == null ? null : tidy(request.clinicalNotes(), MAX_NOTES),
                request == null ? null : request.prescriptionFileId(),
                consentNeeded,
                LabVisitRules.complete(consent) ? tidy(consent.counsellor(), MAX_NAME) : null,
                LabVisitRules.pregnancy(
                    patient.gender(),
                    patient.ageYears(),
                    refs.values(),
                    request == null ? null : request.pregnant()),
                now.plusHours(hours),
                day,
                now,
                currentUser.id()));
    int no = 1;
    for (var tube : LabVisitRules.tubes(items, i -> refs.get(i.tariffId())).entrySet()) {
      store.insertTube(
          id,
          sid + "-" + no++,
          tube.getKey().container(),
          tube.getKey().sampleType(),
          tube.getValue());
    }
    audit.record(
        "LAB_VISIT_CREATED",
        "LAB_VISIT",
        Long.toString(id),
        Map.of("sid", sid, "billId", billId, "tests", items.size(), "tubes", no - 1));
    log.info("Lab visit opened visitId={} tests={} tubes={}", id, items.size(), no - 1);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void makeStat(long billId) {
    store.makeStat(billId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void cancel(long billId) {
    if (store.cancel(billId)) {
      audit.record(
          "LAB_VISIT_CANCELLED",
          "LAB_VISIT",
          Long.toString(store.ofBill(billId).orElseThrow().id()),
          Map.of("billId", billId));
    }
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Visit> ofBill(long billId) {
    return store.ofBill(billId).map(this::view);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public boolean hasResults(long billId) {
    return store.hasResults(billId);
  }

  @Transactional
  public Prescription addPrescription(long patientId, String name, byte[] bytes) {
    if (patients.byId(patientId).isEmpty()) {
      throw new BusinessRuleException(LabError.UNKNOWN_PATIENT);
    }
    StoredFile f =
        files.save(
            "LAB_PRESCRIPTION",
            name,
            bytes,
            Set.of(FileType.PDF, FileType.JPG, FileType.PNG),
            currentUser.id(),
            "PATIENT",
            Long.toString(patientId));
    store.addPrescription(f.id(), patientId, LocalDateTime.now(clock), currentUser.id());
    audit.record(
        "LAB_PRESCRIPTION_ADDED", "PATIENT", Long.toString(patientId), Map.of("fileId", f.id()));
    return new Prescription(f.id(), f.name());
  }

  @Transactional(readOnly = true)
  public FileStore.Opened prescription(long visitId) {
    Long file = store.find(visitId).map(LabVisitStore.Row::rxFileId).orElse(null);
    if (file == null) {
      throw new NotFoundException();
    }
    return files.open(file).orElseThrow(NotFoundException::new);
  }

  @Transactional
  public Visit giveConsent(long visitId, Consent consent) {
    LabVisitStore.Row v = store.find(visitId).orElseThrow(NotFoundException::new);
    if (!LabVisitRules.complete(consent)) {
      throw new BusinessRuleException(LabError.CONSENT, "SID " + v.sid());
    }
    if (!store.giveConsent(
        visitId,
        tidy(consent.counsellor(), MAX_NAME),
        LocalDateTime.now(clock),
        currentUser.id())) {
      throw new ConflictException(LabError.CONSENT_STATE);
    }
    audit.record(
        "LAB_CONSENT_RECORDED", "LAB_VISIT", Long.toString(visitId), Map.of("sid", v.sid()));
    return view(store.find(visitId).orElseThrow());
  }

  /** Every id must have lab details; without them there is no tube to collect into (B-14). */
  private Map<Long, LabTestRef> details(Collection<Long> tariffIds) {
    Set<Long> ids = new HashSet<>(tariffIds);
    Map<Long, LabTestRef> refs =
        tests.byTariffIds(ids).stream()
            .collect(Collectors.toMap(LabTestRef::tariffId, Function.identity()));
    if (refs.size() != ids.size()) {
      throw new BusinessRuleException(LabError.NOT_SET_UP);
    }
    return refs;
  }

  private Visit view(LabVisitStore.Row r) {
    Map<String, Tube> tubes = new LinkedHashMap<>();
    for (LabVisitStore.TubeTest t : store.tubes(r.id())) {
      tubes
          .computeIfAbsent(
              t.code(), c -> new Tube(c, t.container(), t.sampleType(), new ArrayList<>()))
          .tests()
          .add(t.test());
    }
    return new Visit(
        r.id(),
        r.sid(),
        r.token(),
        r.cameBy(),
        r.priority(),
        r.clinicalNotes(),
        r.rxFileId() != null,
        r.consentNeeded(),
        r.consentGiven(),
        r.pregnant(),
        r.reportDueAt(),
        settings
            .amount("lab.reportKeepDays")
            .map(java.math.BigDecimal::intValue)
            .orElse(DEFAULT_KEEP_DAYS),
        r.status(),
        List.copyOf(tubes.values()));
  }

  private static String tidy(String text, int max) {
    if (text == null || text.isBlank()) {
      return null;
    }
    String t = text.strip().replaceAll("\\s+", " ");
    return t.length() > max ? t.substring(0, max) : t;
  }
}
