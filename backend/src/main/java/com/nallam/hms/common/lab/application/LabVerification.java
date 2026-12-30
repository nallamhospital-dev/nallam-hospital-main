package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.domain.LabDeskRules;
import com.nallam.hms.common.lab.domain.LabError;
import com.nallam.hms.common.lab.domain.LabResultRules;
import com.nallam.hms.common.lab.domain.LabVerifyRules;
import com.nallam.hms.common.lab.domain.LabVerifyRules.Block;
import com.nallam.hms.common.lab.domain.LabVerifyRules.Facts;
import com.nallam.hms.common.lab.infrastructure.LabResultStore;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Call;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Overdue;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.ResultSet;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.TestRow;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.VisitFacts;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import com.nallam.hms.common.orders.api.OrderService;
import com.nallam.hms.masters.api.LabTestCatalog;
import com.nallam.hms.masters.api.LabTestCatalog.Format;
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
import com.nallam.hms.platform.api.security.Signatories.Signatory;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Releasing a result (docs/modules/07-lab-part2.md slice L2c): the critical call log (LR-28) and
 * the signatory's verification with the report number (LR-23).
 */
@Service
public class LabVerification {

  static final String TO_SIGN = "LAB_TO_SIGN";
  static final String CRITICAL = "LAB_CRITICAL";
  private static final int MAX_NAME = 120;
  private static final int MAX_NOTE = 200;
  private static final int MAX_VALUES = 300;
  private static final Logger log = LoggerFactory.getLogger(LabVerification.class);

  public enum CallRole {
    DOCTOR,
    WARD_NURSE,
    DUTY_DOCTOR
  }

  public enum Outcome {
    INFORMED,
    NOT_REACHABLE,
    LEFT_MESSAGE
  }

  public record NewCall(
      String toName,
      CallRole toRole,
      String phone,
      Outcome outcome,
      boolean readBack,
      String note) {}

  private final LabResultStore store;
  private final LabResults results;
  private final LabSigning signing;
  private final LabRegister register;
  private final LabTestCatalog catalog;
  private final OrderService orders;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final NotificationService notifications;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  LabVerification(
      LabResultStore store,
      LabResults results,
      LabSigning signing,
      LabRegister register,
      LabTestCatalog catalog,
      OrderService orders,
      NumberService numbers,
      BusinessDateService businessDate,
      NotificationService notifications,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.results = results;
    this.signing = signing;
    this.register = register;
    this.catalog = catalog;
    this.orders = orders;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.notifications = notifications;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  /** Every try is kept; only "informed" with read back opens the way to verification. */
  @Transactional
  public LabResults.Visit logCall(long orderItemId, NewCall in) {
    long visitId = store.visitOfItem(orderItemId).orElseThrow(NotFoundException::new);
    store.lockForWork(visitId);
    ResultSet set = set(orderItemId);
    if (set == null || !set.critical()) {
      throw new ConflictException(LabError.NOT_CRITICAL);
    }
    String name = tidy(in.toName(), MAX_NAME);
    if (name == null) {
      throw new BusinessRuleException(LabError.CALL_TO);
    }
    if (in.outcome() == Outcome.INFORMED && !in.readBack()) {
      throw new BusinessRuleException(LabError.READ_BACK);
    }
    String values =
        store.values(List.of(orderItemId)).getOrDefault(orderItemId, List.of()).stream()
            .filter(v -> LabResultRules.critical(v.flag()))
            .map(v -> v.name() + " " + v.value())
            .collect(Collectors.joining(", "));
    store.addCall(
        new Call(
            orderItemId,
            name,
            in.toRole().name(),
            tidy(in.phone(), 20),
            in.outcome().name(),
            in.outcome() == Outcome.INFORMED,
            tidy(in.note(), MAX_NOTE),
            values.length() > MAX_VALUES ? values.substring(0, MAX_VALUES) : values,
            currentUser.id(),
            LocalDateTime.now(clock)));
    audit.record(
        "LAB_CRITICAL_CALL",
        "LAB_ORDER",
        Long.toString(orderItemId),
        Map.of("outcome", in.outcome().name(), "toRole", in.toRole().name()));
    LabResults.Visit v = results.visit(visitId);
    if (v.tests().stream().noneMatch(LabResults.Test::callNeeded)) {
      notifications.close(CRITICAL, Long.toString(visitId));
    }
    return v;
  }

  /** LR-23, LR-28: signs the results exactly as the doctor saw them ({@code version}). */
  @Transactional
  public LabResults.Visit verify(long orderItemId, int version) {
    long visitId = store.visitOfItem(orderItemId).orElseThrow(NotFoundException::new);
    if (LabDeskRules.billGoing(store.lockForWork(visitId))) {
      throw new ConflictException(LabError.BILL_GOING);
    }
    VisitFacts v = store.visit(visitId).orElseThrow(NotFoundException::new);
    if (!v.open()) {
      throw new NotFoundException();
    }
    ResultSet set = set(orderItemId);
    if (set != null && set.verifiedAt() != null) {
      throw new ConflictException(LabError.RELEASED, "This test");
    }
    long me = currentUser.id();
    Optional<Signatory> signatory = signing.signatory(me);
    refuse(
        LabVerifyRules.block(
            signing.policy(),
            new Facts(
                set != null,
                currentUser.has(LabSigning.VERIFY),
                signatory.isPresent(),
                set != null
                    && LabResults.mine(
                        set, store.history(List.of(orderItemId)).get(orderItemId), me),
                set != null && set.critical(),
                set != null
                    && LabResults.informed(
                        set, store.calls(List.of(orderItemId)).get(orderItemId)))));
    String reportNo = numbers.next(NumberKey.LAB_REPORT, businessDate.today());
    Format test =
        store.tests(visitId).stream()
            .filter(r -> r.orderItemId() == orderItemId)
            .findFirst()
            .flatMap(r -> catalog.formats(List.of(r.tariffId())).stream().findFirst())
            .orElse(null);
    if (!store.verify(
        orderItemId,
        version,
        reportNo,
        signing.signature(me),
        LabReports.head(test),
        LocalDateTime.now(clock))) {
      throw new ConflictException(LabError.CHANGED);
    }
    register.released(v, orderItemId, test, store.values(List.of(orderItemId)).get(orderItemId));
    orders.markItemStatus(orderItemId, ItemStatus.COMPLETED);
    audit.record(
        "LAB_REPORT_VERIFIED",
        "LAB_ORDER",
        Long.toString(orderItemId),
        Map.of("sid", v.sid(), "reportNo", reportNo));
    if (!store.anyToVerify(visitId)) {
      notifications.close(TO_SIGN, Long.toString(visitId));
    }
    if (allDone(store.tests(visitId))) {
      notifications.send(
          new Notice(
              "LAB_REPORT_READY",
              Notice.Severity.SUCCESS,
              "Report ready — SID " + v.sid(),
              "Every test of this visit is verified.",
              Set.of("LAB", "RECEPTION"),
              null,
              "LAB_VISIT",
              Long.toString(visitId),
              me));
    }
    log.info("Lab report verified orderItemId={} reportNo={}", orderItemId, reportNo);
    return results.visit(visitId);
  }

  /** Tells the owner, once per critical value, when nobody has informed the doctor in time. */
  @Transactional
  public int escalate() {
    if (!signing.policy().callRequired()) {
      return 0;
    }
    int mins = signing.escalateMins();
    LocalDateTime now = LocalDateTime.now(clock);
    int told = 0;
    for (Overdue o : store.overdueCriticals(now.minusMinutes(mins), now.minusDays(1))) {
      if (!store.claimEscalation(o, now)) {
        continue;
      }
      notifications.send(
          new Notice(
              "LAB_CRITICAL_NOT_INFORMED",
              Notice.Severity.CRITICAL,
              "Critical value not informed — SID " + o.sid(),
              "No read-back call to the doctor is logged after " + mins + " minutes.",
              Set.of("LAB", "SUPER_ADMIN"),
              null,
              "LAB_VISIT",
              Long.toString(o.visitId()),
              null));
      told++;
    }
    return told;
  }

  private static boolean allDone(List<TestRow> tests) {
    return tests.stream()
        .filter(t -> !"CANCELLED".equals(t.itemStatus()))
        .allMatch(t -> "COMPLETED".equals(t.itemStatus()));
  }

  private static void refuse(Block block) {
    switch (block) {
      case NOT_ENTERED -> throw new ConflictException(LabError.NOT_ENTERED);
      case NOT_SIGNATORY -> throw new BusinessRuleException(LabError.NOT_SIGNATORY);
      case OWN_ENTRY -> throw new ConflictException(LabError.OWN_ENTRY);
      case CALL_NEEDED -> throw new ConflictException(LabError.CALL_NEEDED);
      case NONE -> {}
    }
  }

  private ResultSet set(long orderItemId) {
    return store.sets(List.of(orderItemId)).get(orderItemId);
  }

  private static String tidy(String text, int max) {
    if (text == null || text.isBlank()) {
      return null;
    }
    String t = text.strip().replaceAll("\\s+", " ");
    return t.length() > max ? t.substring(0, max) : t;
  }
}
