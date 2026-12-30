package com.nallam.hms.masters.application;

import com.nallam.hms.masters.api.LabTestCatalog;
import com.nallam.hms.masters.domain.LabTestRules;
import com.nallam.hms.masters.domain.LabTestRules.Range;
import com.nallam.hms.masters.domain.LabTestRules.Test;
import com.nallam.hms.masters.domain.MasterError;
import com.nallam.hms.masters.domain.MasterRules;
import com.nallam.hms.masters.infrastructure.LabTestStore;
import com.nallam.hms.masters.infrastructure.LabTestStore.Row;
import com.nallam.hms.masters.infrastructure.TariffStore;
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
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Lab Test list (docs/modules/07-lab.md §6). A test is one price-list row plus its lab details,
 * saved together, so Reception and the lab can never see two prices. Every save keeps a full copy.
 */
@Service
public class LabTests implements LabTestCatalog {

  private static final Set<String> TELL =
      Set.of("RECEPTION", "BILLING", "LAB", "ADMIN", "SUPER_ADMIN");
  private static final Logger log = LoggerFactory.getLogger(LabTests.class);

  public record View(
      long id, Test test, boolean active, int version, LocalDateTime updatedAt, String updatedBy) {}

  public record VersionView(
      int version, List<String> changes, String reason, LocalDateTime at, String by) {}

  private final LabTestStore store;
  private final TariffStore tariff;
  private final NotificationService notifications;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final Clock clock;

  LabTests(
      LabTestStore store,
      TariffStore tariff,
      NotificationService notifications,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      Clock clock) {
    this.store = store;
    this.tariff = tariff;
    this.notifications = notifications;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public List<LabTestRef> byTariffIds(Collection<Long> tariffIds) {
    return store.tests(tariffIds).stream()
        .map(
            r ->
                new LabTestRef(
                    r.id(),
                    r.test().name(),
                    r.test().sampleType(),
                    r.test().container(),
                    r.test().tatHours(),
                    r.test().rxRequired(),
                    r.test().consentRequired(),
                    r.test().confidential(),
                    r.test().parameters().stream()
                        .anyMatch(p -> p.ranges().stream().anyMatch(Range::pregnant))))
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<Format> formats(Collection<Long> tariffIds) {
    return store.tests(tariffIds).stream()
        .map(
            r ->
                new Format(
                    r.id(),
                    r.test().code(),
                    r.test().name(),
                    r.test().department(),
                    r.test().sampleType(),
                    r.test().method(),
                    r.test().note(),
                    r.test().confidential(),
                    r.test().notifiable(),
                    r.test().parameters().stream()
                        .map(
                            p ->
                                new ParameterRef(
                                    p.name(),
                                    p.kind(),
                                    p.unit(),
                                    p.low(),
                                    p.high(),
                                    p.critLow(),
                                    p.critHigh(),
                                    p.expected(),
                                    p.ranges().stream()
                                        .map(
                                            g ->
                                                new RangeRef(
                                                    g.label(),
                                                    g.sex(),
                                                    g.ageFromDays(),
                                                    g.ageToDays(),
                                                    g.pregnant(),
                                                    g.low(),
                                                    g.high(),
                                                    g.critLow(),
                                                    g.critHigh()))
                                        .toList()))
                        .toList()))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<View> list() {
    return views(store.tests(null));
  }

  @Transactional(readOnly = true)
  public View get(long id) {
    return views(List.of(row(id))).getFirst();
  }

  @Transactional(readOnly = true)
  public List<VersionView> versions(long id) {
    row(id);
    List<LabTestStore.Version> rows = store.versions(id);
    Map<Long, String> names =
        userNames.of(rows.stream().map(LabTestStore.Version::by).distinct().toList());
    return rows.stream()
        .map(
            v ->
                new VersionView(
                    v.version(), v.changes(), v.reason(), v.at(), names.getOrDefault(v.by(), "")))
        .toList();
  }

  @Transactional
  public View add(Test in) {
    Test t = LabTestRules.clean(in);
    free(t, 0, null);
    LocalDateTime at = LocalDateTime.now(clock);
    long by = currentUser.id();
    long id = tariff.insert(t.code(), price(t, true), "New lab test", at, by);
    store.insert(id, t, at, by);
    store.addVersion(row(id), List.of("Test added"), "New test", at, by);
    audit.record(
        "LAB_TEST_CREATED",
        "LAB_TEST",
        Long.toString(id),
        Map.of("code", t.code(), "price", t.price().toPlainString()));
    tell(
        id,
        Notice.Severity.INFO,
        "New lab test: " + t.name(),
        t.code() + " · ₹" + money(t.price()) + " · " + t.sampleType() + ". It can be billed now.");
    log.info("Lab test added tariffId={} code={}", id, t.code());
    return get(id);
  }

  @Transactional
  public View change(long id, int version, Test in, String reasonText) {
    Row before = held(id, version);
    Test t = LabTestRules.clean(in);
    List<String> changes = LabTestRules.changes(before.test(), t);
    if (changes.isEmpty()) {
      throw new BusinessRuleException(MasterError.NOTHING_CHANGED);
    }
    String reason = reason(reasonText);
    free(t, id, before.test().code());
    LocalDateTime at = LocalDateTime.now(clock);
    save(before, t, before.active(), reason, at);
    if (!t.code().equals(before.test().code())) {
      tariff.rename(id, t.code());
    }
    Row saved = row(id);
    store.addVersion(saved, changes, reason, at, currentUser.id());
    audit.record(
        "LAB_TEST_UPDATED",
        "LAB_TEST",
        Long.toString(id),
        Map.of("version", saved.version(), "changes", changes, "reason", reason));
    if (t.price().compareTo(before.test().price()) != 0) {
      tell(
          id,
          Notice.Severity.INFO,
          "Lab price changed: " + t.name(),
          "₹"
              + money(before.test().price())
              + " → ₹"
              + money(t.price())
              + " from now. Bills already made keep the old price.");
    }
    log.info("Lab test changed tariffId={} version={}", id, saved.version());
    return get(id);
  }

  /** Stop or offer again (L-8); work already billed is still finished. */
  @Transactional
  public View setActive(long id, int version, boolean active, String reasonText) {
    Row before = held(id, version);
    if (before.active() == active) {
      throw new BusinessRuleException(MasterError.NOTHING_CHANGED);
    }
    String reason = reason(reasonText);
    LocalDateTime at = LocalDateTime.now(clock);
    save(before, before.test(), active, reason, at);
    Row saved = row(id);
    store.addVersion(
        saved, List.of(active ? "Offered again" : "Stopped"), reason, at, currentUser.id());
    audit.record(
        active ? "LAB_TEST_ACTIVATED" : "LAB_TEST_DEACTIVATED",
        "LAB_TEST",
        Long.toString(id),
        Map.of("code", before.test().code(), "reason", reason));
    tell(
        id,
        active ? Notice.Severity.INFO : Notice.Severity.WARNING,
        (active ? "Lab test available again: " : "Lab test stopped: ") + before.test().name(),
        reason);
    return get(id);
  }

  private void save(Row before, Test t, boolean active, String reason, LocalDateTime at) {
    tariff
        .update(before.id(), before.tariffVersion(), price(t, active), reason, at, currentUser.id())
        .orElseThrow(() -> new ConflictException(MasterError.CHANGED));
    store.update(before.id(), t, at, currentUser.id());
  }

  private Row held(long id, int version) {
    Integer now = store.lockVersion(id);
    if (now == null) {
      throw new NotFoundException(MasterError.NOT_FOUND);
    }
    if (now != version) {
      throw new ConflictException(MasterError.CHANGED);
    }
    return row(id);
  }

  private Row row(long id) {
    return store.tests(List.of(id)).stream()
        .findFirst()
        .orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
  }

  private void free(Test t, long id, String oldCode) {
    if (!t.code().equals(oldCode) && tariff.codeTaken(t.code())) {
      throw new ConflictException(MasterError.CODE_TAKEN, t.code());
    }
    if (store.nameTaken(t.name(), id)) {
      throw new ConflictException(MasterError.NAME_TAKEN, t.name());
    }
  }

  private static TariffStore.Fields price(Test t, boolean active) {
    return new TariffStore.Fields(
        t.name(), "LAB", "LAB", t.price(), "EACH", true, true, false, active);
  }

  private static String reason(String text) {
    String reason = MasterRules.text(text);
    if (reason == null) {
      throw new BusinessRuleException(MasterError.REASON);
    }
    return reason;
  }

  private static String money(BigDecimal v) {
    return LabTestRules.number(v).toPlainString();
  }

  private void tell(long id, Notice.Severity severity, String title, String message) {
    notifications.send(
        Notice.toRoles("LAB_TEST_CHANGED", severity, title, message, TELL)
            .about("LAB_TEST", Long.toString(id))
            .by(currentUser.id()));
  }

  private List<View> views(List<Row> rows) {
    List<Long> ids = rows.stream().map(Row::updatedBy).filter(Objects::nonNull).distinct().toList();
    Map<Long, String> names = ids.isEmpty() ? Map.of() : userNames.of(ids);
    return rows.stream()
        .map(
            r ->
                new View(
                    r.id(),
                    r.test(),
                    r.active(),
                    r.version(),
                    r.updatedAt(),
                    r.updatedBy() == null ? "" : names.getOrDefault(r.updatedBy(), "")))
        .toList();
  }
}
