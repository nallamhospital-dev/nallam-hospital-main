package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.domain.LabError;
import com.nallam.hms.common.lab.infrastructure.LabReportStore;
import com.nallam.hms.common.lab.infrastructure.LabReportStore.Notifiable;
import com.nallam.hms.common.lab.infrastructure.LabResultStore;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Value;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.VisitFacts;
import com.nallam.hms.masters.api.LabTestCatalog.Format;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The notifiable disease register (LR-27): TB to Ni-kshay, other diseases to IHIP / IDSP. */
@Service
public class LabRegister {

  private static final String TYPE = "LAB_NOTIFIABLE";
  private static final int DEFAULT_HOURS = 24;
  private static final Set<String> TELL = Set.of("LAB", "SUPER_ADMIN");

  public record Case(
      long orderItemId,
      long visitId,
      String sid,
      String patientName,
      String uhid,
      String gender,
      String mobile,
      String test,
      String result,
      String program,
      String status,
      boolean overdue,
      LocalDateTime positiveAt,
      LocalDateTime dueAt,
      String portalRef,
      String note,
      String reportedBy,
      LocalDateTime reportedAt) {}

  private final LabReportStore store;
  private final LabResultStore results;
  private final LabSigning signing;
  private final PatientDirectory patients;
  private final NotificationService notifications;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  LabRegister(
      LabReportStore store,
      LabResultStore results,
      LabSigning signing,
      PatientDirectory patients,
      NotificationService notifications,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.results = results;
    this.signing = signing;
    this.patients = patients;
    this.notifications = notifications;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  /** Called when a result is released or amended: any flagged value of such a test is positive. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void released(VisitFacts v, long orderItemId, Format test, List<Value> values) {
    if (test == null || test.notifiable() == null) {
      return;
    }
    if (values.stream().allMatch(x -> x.flag().isEmpty())) {
      store.withdraw(orderItemId);
      return;
    }
    LocalDateTime now = LocalDateTime.now(clock);
    int hours = signing.number("lab.notifyWithinHours", DEFAULT_HOURS);
    if (!store.positive(orderItemId, test.notifiable(), now, now.plusHours(hours))) {
      return;
    }
    audit.record(
        "NOTIFIABLE_POSITIVE",
        "LAB_ORDER",
        Long.toString(orderItemId),
        Map.of("sid", v.sid(), "program", test.notifiable()));
    notifications.send(
        new Notice(
            TYPE,
            Notice.Severity.CRITICAL,
            "Notifiable disease — SID " + v.sid(),
            "Report it on " + portal(test.notifiable()) + " within " + hours + " hours.",
            TELL,
            null,
            "LAB_ORDER",
            Long.toString(orderItemId),
            currentUser.id()));
  }

  @Transactional(readOnly = true)
  public List<Case> cases() {
    List<Notifiable> rows = store.register();
    Map<Long, List<Value>> values =
        results.values(rows.stream().map(Notifiable::orderItemId).toList());
    Map<Long, String> names =
        signing.names(
            rows.stream().map(Notifiable::reportedBy).filter(Objects::nonNull).distinct().toList());
    Map<Long, PatientRef> people = new HashMap<>();
    LocalDateTime now = LocalDateTime.now(clock);
    return rows.stream()
        .map(
            n -> {
              PatientRef p =
                  people.computeIfAbsent(n.patientId(), id -> patients.byId(id).orElse(null));
              return new Case(
                  n.orderItemId(),
                  n.visitId(),
                  n.sid(),
                  p == null ? "Unknown patient" : p.fullName(),
                  p == null ? null : p.uhid(),
                  p == null ? null : p.gender(),
                  p == null ? null : p.mobile(),
                  n.test(),
                  values.getOrDefault(n.orderItemId(), List.of()).stream()
                      .filter(x -> !x.flag().isEmpty())
                      .map(x -> x.name() + ": " + x.value())
                      .collect(Collectors.joining("; ")),
                  n.program(),
                  n.status(),
                  "PENDING".equals(n.status()) && !n.dueAt().isAfter(now),
                  n.positiveAt(),
                  n.dueAt(),
                  n.portalRef(),
                  n.note(),
                  n.reportedBy() == null ? null : names.get(n.reportedBy()),
                  n.reportedAt());
            })
        .toList();
  }

  @Transactional
  public List<Case> reported(long orderItemId, String portalRef, String note) {
    String ref = LabResults.tidy(portalRef, 60);
    if (ref == null) {
      throw new BusinessRuleException(LabError.PORTAL_ID);
    }
    if (!store.reported(
        orderItemId, ref, LabResults.tidy(note, 200), LocalDateTime.now(clock), currentUser.id())) {
      throw new ConflictException(LabError.NOT_PENDING);
    }
    audit.record(
        "NOTIFIABLE_REPORTED", "LAB_ORDER", Long.toString(orderItemId), Map.of("portalRef", ref));
    notifications.close(TYPE, Long.toString(orderItemId));
    return cases();
  }

  /** Tells the lab and the owner once when a case passes its deadline. */
  @Transactional
  public int tellOverdue() {
    LocalDateTime now = LocalDateTime.now(clock);
    int told = 0;
    for (Notifiable n : store.overdue(now)) {
      if (!store.claimOverdue(n.orderItemId(), now)) {
        continue;
      }
      notifications.send(
          new Notice(
              TYPE,
              Notice.Severity.CRITICAL,
              "Notifiable disease overdue — SID " + n.sid(),
              "Not yet reported on " + portal(n.program()) + ".",
              TELL,
              null,
              "LAB_ORDER",
              Long.toString(n.orderItemId()),
              null));
      told++;
    }
    return told;
  }

  private static String portal(String program) {
    return "TB".equals(program) ? "Ni-kshay" : "IHIP / IDSP";
  }
}
