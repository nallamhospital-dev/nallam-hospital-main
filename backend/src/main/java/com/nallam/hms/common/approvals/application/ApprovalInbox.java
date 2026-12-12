package com.nallam.hms.common.approvals.application;

import com.nallam.hms.common.approvals.api.ApprovalDecided;
import com.nallam.hms.common.approvals.api.ApprovalService;
import com.nallam.hms.common.approvals.api.ApprovalType;
import com.nallam.hms.common.approvals.domain.ApprovalError;
import com.nallam.hms.common.approvals.domain.ApprovalStatus;
import com.nallam.hms.common.approvals.infrastructure.ApprovalStore;
import com.nallam.hms.common.approvals.infrastructure.ApprovalStore.Stored;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The Approvals page and {@link ApprovalService} (K14 §1). */
@Service
public class ApprovalInbox implements ApprovalService {

  public record Item(
      long id,
      ApprovalType type,
      String typeLabel,
      String refType,
      long refId,
      String refLabel,
      BigDecimal amount,
      BigDecimal pct,
      String reason,
      Map<String, String> snapshot,
      String requestedBy,
      LocalDateTime requestedAt,
      int version) {}

  public record TypeCount(ApprovalType type, String label, int count) {}

  public record Inbox(List<Item> items, BigDecimal totalAmount, List<TypeCount> types) {}

  private static final int MAX_TEXT = 300;
  private static final Logger log = LoggerFactory.getLogger(ApprovalInbox.class);

  private final ApprovalStore store;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final NotificationService notifications;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  ApprovalInbox(
      ApprovalStore store,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      NotificationService notifications,
      ApplicationEventPublisher events,
      Clock clock) {
    this.store = store;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.notifications = notifications;
    this.events = events;
    this.clock = clock;
  }

  @Override
  @Transactional
  public Requested request(NewRequest r) {
    String reason = tidy(r.reason());
    if (reason == null) {
      throw new BusinessRuleException(ApprovalError.REASON_REQUIRED);
    }
    if (r.type() == null || r.refType() == null || r.refType().isBlank()) {
      throw new BusinessRuleException(ApprovalError.BAD_REQUEST, "type and reference");
    }
    long me = currentUser.id();
    LocalDateTime now = LocalDateTime.now(clock);
    boolean atOnce = currentUser.has(r.type().decidedWith());
    long id =
        store.insert(
            new ApprovalStore.NewRow(
                r.type(),
                r.refType(),
                r.refId(),
                r.refLabel(),
                r.patientId(),
                r.amount(),
                r.pct(),
                reason,
                r.snapshot(),
                atOnce ? ApprovalStatus.APPROVED : ApprovalStatus.PENDING,
                me,
                now,
                atOnce ? me : null,
                atOnce ? now : null));
    audit.record(
        "APPROVAL_REQUESTED",
        "APPROVAL",
        Long.toString(id),
        details(r.type(), r.refType(), r.refId(), r.amount()));
    if (atOnce) {
      audit.record(
          "APPROVAL_APPROVED", "APPROVAL", Long.toString(id), Map.of("selfApproved", true));
      events.publishEvent(
          new ApprovalDecided(id, r.type(), r.refType(), r.refId(), true, me, null));
    }
    log.info("Approval requested requestId={} type={} atOnce={}", id, r.type(), atOnce);
    return new Requested(id, atOnce);
  }

  /** Everything the signed-in user can decide, oldest first; never their own requests. */
  @Transactional(readOnly = true)
  public Inbox inbox() {
    List<ApprovalType> mine =
        Arrays.stream(ApprovalType.values()).filter(t -> currentUser.has(t.decidedWith())).toList();
    List<Stored> rows = store.pending(mine, currentUser.id());
    Map<Long, String> names =
        rows.isEmpty()
            ? Map.of()
            : userNames.of(rows.stream().map(Stored::requestedBy).distinct().toList());
    List<Item> items = rows.stream().map(s -> item(s, names)).toList();
    Map<ApprovalType, Long> counts =
        rows.stream()
            .collect(
                Collectors.groupingBy(Stored::type, LinkedHashMap::new, Collectors.counting()));
    return new Inbox(
        items,
        rows.stream()
            .map(Stored::amount)
            .filter(a -> a != null)
            .reduce(BigDecimal.ZERO, BigDecimal::add),
        counts.entrySet().stream()
            .map(e -> new TypeCount(e.getKey(), e.getKey().label(), e.getValue().intValue()))
            .toList());
  }

  @Transactional(readOnly = true)
  public int count() {
    List<ApprovalType> mine =
        Arrays.stream(ApprovalType.values()).filter(t -> currentUser.has(t.decidedWith())).toList();
    return store.pending(mine, currentUser.id()).size();
  }

  @Transactional
  public void approve(long id, int version, String note) {
    decide(id, version, ApprovalStatus.APPROVED, tidy(note));
  }

  @Transactional
  public void reject(long id, int version, String note) {
    String reason = tidy(note);
    if (reason == null) {
      throw new BusinessRuleException(ApprovalError.REJECT_REASON);
    }
    decide(id, version, ApprovalStatus.REJECTED, reason);
  }

  /** Only the requester, only while it waits; nothing moves on the raising side. */
  @Transactional
  public void withdraw(long id) {
    Stored s = store.lock(id).orElseThrow(NotFoundException::new);
    if (s.requestedBy() != currentUser.id()) {
      throw new PermissionDeniedException(ApprovalError.NOT_YOUR_REQUEST);
    }
    requirePending(s, ApprovalStatus.WITHDRAWN);
    if (!store.decide(
        id, s.version(), ApprovalStatus.WITHDRAWN, null, LocalDateTime.now(clock), null)) {
      throw new ConflictException(ApprovalError.CHANGED);
    }
    audit.record(
        "APPROVAL_WITHDRAWN", "APPROVAL", Long.toString(id), Map.of("type", s.type().name()));
    log.info("Approval withdrawn requestId={}", id);
  }

  private void decide(long id, int version, ApprovalStatus to, String note) {
    Stored s = store.lock(id).orElseThrow(NotFoundException::new);
    long me = currentUser.id();
    if (!currentUser.has(s.type().decidedWith())) {
      throw new PermissionDeniedException(ApprovalError.NOT_YOURS_TO_DECIDE);
    }
    if (s.requestedBy() == me) {
      throw new PermissionDeniedException(ApprovalError.OWN_REQUEST);
    }
    requirePending(s, to);
    if (s.version() != version
        || !store.decide(id, version, to, me, LocalDateTime.now(clock), note)) {
      throw new ConflictException(ApprovalError.CHANGED);
    }
    boolean approved = to == ApprovalStatus.APPROVED;
    audit.record(
        approved ? "APPROVAL_APPROVED" : "APPROVAL_REJECTED",
        "APPROVAL",
        Long.toString(id),
        details(s.type(), s.refType(), s.refId(), s.amount()));
    String what = s.type().label() + (s.refLabel() == null ? "" : " for " + s.refLabel());
    notifications.send(
        new Notice(
            "APPROVAL_DECIDED",
            approved ? Notice.Severity.SUCCESS : Notice.Severity.WARNING,
            approved ? "Request approved" : "Request rejected",
            what + (approved ? " was approved." : " was rejected: " + note),
            Set.of(),
            s.requestedBy(),
            "APPROVAL",
            Long.toString(id),
            me));
    events.publishEvent(
        new ApprovalDecided(id, s.type(), s.refType(), s.refId(), approved, me, note));
    log.info("Approval decided requestId={} approved={}", id, approved);
  }

  private static void requirePending(Stored s, ApprovalStatus to) {
    if (!s.status().canMoveTo(to)) {
      throw new ConflictException(
          ApprovalError.INVALID_STATE, s.status().name().toLowerCase(java.util.Locale.ROOT));
    }
  }

  private static Map<String, Object> details(
      ApprovalType type, String refType, long refId, BigDecimal amount) {
    Map<String, Object> d = new LinkedHashMap<>();
    d.put("type", type.name());
    d.put("refType", refType);
    d.put("refId", refId);
    if (amount != null) {
      d.put("amount", amount.toPlainString());
    }
    return d;
  }

  private static Item item(Stored s, Map<Long, String> names) {
    return new Item(
        s.id(),
        s.type(),
        s.type().label(),
        s.refType(),
        s.refId(),
        s.refLabel(),
        s.amount(),
        s.pct(),
        s.reason(),
        s.snapshot(),
        names.getOrDefault(s.requestedBy(), ""),
        s.requestedAt(),
        s.version());
  }

  private static String tidy(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    String t = text.strip().replaceAll("\\s+", " ");
    return t.length() > MAX_TEXT ? t.substring(0, MAX_TEXT) : t;
  }
}
