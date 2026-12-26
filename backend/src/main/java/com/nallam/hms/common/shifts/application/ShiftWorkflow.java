package com.nallam.hms.common.shifts.application;

import com.nallam.hms.common.payments.api.PaymentKind;
import com.nallam.hms.common.payments.api.PaymentMode;
import com.nallam.hms.common.payments.infrastructure.PaymentStore;
import com.nallam.hms.common.shifts.api.Counter;
import com.nallam.hms.common.shifts.api.ShiftClosed;
import com.nallam.hms.common.shifts.api.ShiftService;
import com.nallam.hms.common.shifts.application.ShiftViews.Current;
import com.nallam.hms.common.shifts.application.ShiftViews.Handover;
import com.nallam.hms.common.shifts.application.ShiftViews.ModeTotal;
import com.nallam.hms.common.shifts.application.ShiftViews.Person;
import com.nallam.hms.common.shifts.application.ShiftViews.Register;
import com.nallam.hms.common.shifts.application.ShiftViews.Report;
import com.nallam.hms.common.shifts.application.ShiftViews.Row;
import com.nallam.hms.common.shifts.application.ShiftViews.Setup;
import com.nallam.hms.common.shifts.application.ShiftViews.Slot;
import com.nallam.hms.common.shifts.application.ShiftViews.Summary;
import com.nallam.hms.common.shifts.application.ShiftViews.Transaction;
import com.nallam.hms.common.shifts.domain.CashRules;
import com.nallam.hms.common.shifts.domain.ShiftError;
import com.nallam.hms.common.shifts.domain.ShiftStatus;
import com.nallam.hms.common.shifts.infrastructure.ShiftStore;
import com.nallam.hms.common.shifts.infrastructure.ShiftStore.Stored;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.Permissions;
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * My Shift, the handover and the Shift Register (K13). Endpoint permissions sit on the controller;
 * this class keeps the row rules: only one's own drawer, no handover to oneself, no verifying one's
 * own shift, a note for a difference above the tolerance, and every move along K18.
 */
@Service
public class ShiftWorkflow implements ShiftService {

  static final String DEFAULT_FLOAT = "shift.defaultFloat";
  static final String TOLERANCE = "shift.varianceTolerance";
  static final String DENOMINATIONS = "shift.denominations";
  static final String SLOTS = "shift.slots";
  private static final String OWNER_ROLE = "SUPER_ADMIN";
  private static final int MAX_RANGE_DAYS = 92;
  private static final int MAX_NOTE = 200;

  private static final Logger log = LoggerFactory.getLogger(ShiftWorkflow.class);

  private final ShiftStore store;
  private final PaymentStore payments;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final SettingsReader settings;
  private final NotificationService notifications;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  ShiftWorkflow(
      ShiftStore store,
      PaymentStore payments,
      NumberService numbers,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      SettingsReader settings,
      NotificationService notifications,
      ApplicationEventPublisher events,
      Clock clock) {
    this.store = store;
    this.payments = payments;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.settings = settings;
    this.notifications = notifications;
    this.events = events;
    this.clock = clock;
  }

  public record StartCommand(String slotName, Map<Integer, Integer> count) {}

  public record CloseCommand(
      int version, Map<Integer, Integer> count, Long handoverTo, String note) {}

  @Override
  @Transactional
  public Optional<OpenShift> requireOpenShift() {
    Optional<Stored> running =
        store.running(currentUser.id()).filter(s -> s.status() == ShiftStatus.OPEN);
    if (running.isPresent()) {
      // The lock keeps a close from slipping in between this check and the payment's insert.
      Stored s = store.lock(running.get().id()).orElseThrow();
      if (s.status() == ShiftStatus.OPEN) {
        return Optional.of(new OpenShift(s.id(), s.shiftNo(), s.counter()));
      }
    }
    if (currentUser.has(Permissions.SHIFT_REPORT)) {
      return Optional.empty();
    }
    throw new BusinessRuleException(ShiftError.NO_OPEN_SHIFT);
  }

  @Transactional(readOnly = true)
  public Current current() {
    long me = currentUser.id();
    Report shift = store.running(me).map(s -> report(s, false)).orElse(null);
    Handover waiting =
        store.handoversWaitingFor(me).stream()
            .findFirst()
            .map(s -> new Handover(row(s, names(List.of(s))), store.count(s.id(), "CLOSING")))
            .orElse(null);
    return new Current(shift, waiting, setup(me));
  }

  @Transactional
  public Report start(StartCommand cmd) {
    long me = currentUser.id();
    if (!store.handoversWaitingFor(me).isEmpty()) {
      throw new ConflictException(ShiftError.HANDOVER_WAITING);
    }
    List<CashRules.Slot> slots = slots();
    String slot =
        slots.stream()
            .map(CashRules.Slot::name)
            .filter(n -> n.equals(cmd.slotName()))
            .findFirst()
            .orElseThrow(() -> new BusinessRuleException(ShiftError.UNKNOWN_SLOT));
    Map<Integer, Integer> count = safe(cmd.count());
    BigDecimal opening = CashRules.denominationTotal(count, denominations());
    LocalDate day = businessDate.today();
    String shiftNo = numbers.next(NumberKey.SHIFT, day);
    long id =
        store
            .insert(shiftNo, me, counterOf(), slot, day, LocalDateTime.now(clock), opening)
            .orElseThrow(() -> new ConflictException(ShiftError.ALREADY_RUNNING));
    store.saveCount(id, "OPENING", count);
    audit.record(
        "SHIFT_STARTED",
        "SHIFT",
        Long.toString(id),
        Map.of("shiftNo", shiftNo, "slot", slot, "openingFloat", opening.toPlainString()));
    log.info("Shift started shiftId={}", id);
    return report(store.find(id).orElseThrow(), false);
  }

  @Transactional
  public Report close(long id, CloseCommand cmd) {
    long me = currentUser.id();
    Stored s = store.lock(id).orElseThrow(NotFoundException::new);
    if (s.userId() != me) {
      throw new PermissionDeniedException(ShiftError.NOT_YOURS);
    }
    ShiftStatus to = cmd.handoverTo() == null ? ShiftStatus.CLOSED : ShiftStatus.HANDOVER_PENDING;
    requireMove(s, to);
    if (cmd.handoverTo() != null) {
      if (cmd.handoverTo() == me) {
        throw new BusinessRuleException(ShiftError.HANDOVER_TO_SELF);
      }
      if (!userNames.holding(Permissions.SHIFT_OWN).containsKey(cmd.handoverTo())) {
        throw new BusinessRuleException(ShiftError.HANDOVER_PERSON);
      }
    }
    Map<Integer, Integer> count = safe(cmd.count());
    BigDecimal counted = CashRules.denominationTotal(count, denominations());
    Summary sum = summary(s, payments.forShift(id));
    BigDecimal difference = counted.subtract(sum.expectedCash());
    String note = tidy(cmd.note());
    BigDecimal tolerance = amount(TOLERANCE, "50");
    if (CashRules.noteRequired(difference, tolerance) && note == null) {
      throw new BusinessRuleException(ShiftError.NOTE_REQUIRED, tolerance.toPlainString());
    }
    ShiftStore.Closing closing =
        new ShiftStore.Closing(
            LocalDateTime.now(clock),
            sum.expectedCash(),
            counted,
            difference,
            note,
            cmd.handoverTo(),
            cmd.handoverTo() == null ? null : counted);
    if (!store.close(id, cmd.version(), to, closing)) {
      throw new ConflictException(ShiftError.CHANGED);
    }
    store.saveCount(id, "CLOSING", count);
    Map<String, Object> details = new LinkedHashMap<>();
    details.put("shiftNo", s.shiftNo());
    details.put("expectedCash", sum.expectedCash().toPlainString());
    details.put("countedCash", counted.toPlainString());
    details.put("difference", difference.toPlainString());
    if (cmd.handoverTo() != null) {
      details.put("handoverTo", cmd.handoverTo());
    }
    audit.record("SHIFT_CLOSED", "SHIFT", Long.toString(id), details);
    String result =
        difference.signum() == 0
            ? "matched"
            : (difference.signum() < 0 ? "short ₹" : "excess ₹") + difference.abs().toPlainString();
    notifications.send(
        Notice.toRoles(
                "SHIFT_CLOSED",
                difference.signum() == 0 ? Notice.Severity.INFO : Notice.Severity.WARNING,
                "Shift " + s.shiftNo() + " closed",
                "Cash ₹"
                    + counted.toPlainString()
                    + ", online ₹"
                    + sum.online().toPlainString()
                    + ", refunds ₹"
                    + sum.refunded().toPlainString()
                    + " — "
                    + result
                    + ".",
                Set.of(OWNER_ROLE))
            .about("SHIFT", Long.toString(id))
            .by(me));
    if (cmd.handoverTo() != null) {
      notifications.send(
          new Notice(
              "SHIFT_HANDOVER",
              Notice.Severity.WARNING,
              "Cash handed over to you",
              "Count ₹"
                  + counted.toPlainString()
                  + " from shift "
                  + s.shiftNo()
                  + " and accept it.",
              Set.of(),
              cmd.handoverTo(),
              "SHIFT",
              Long.toString(id),
              me));
    }
    events.publishEvent(new ShiftClosed(id, s.shiftNo(), me, cmd.handoverTo() != null));
    log.info("Shift closed shiftId={} handover={}", id, cmd.handoverTo() != null);
    return report(store.find(id).orElseThrow(), false);
  }

  @Transactional
  public Report acceptHandover(long id, String note) {
    Stored s = handoverFor(id);
    // Accepted cash is the opening float of the next shift (D-043). Taken into a running shift it
    // would be counted at closing without ever being expected.
    if (store.running(currentUser.id()).filter(r -> r.status() == ShiftStatus.OPEN).isPresent()) {
      throw new ConflictException(ShiftError.CLOSE_FIRST);
    }
    if (!store.acceptHandover(id, s.version(), LocalDateTime.now(clock), tidy(note))) {
      throw new ConflictException(ShiftError.CHANGED);
    }
    audit.record(
        "SHIFT_HANDOVER_ACCEPTED",
        "SHIFT",
        Long.toString(id),
        Map.of("shiftNo", s.shiftNo(), "amount", s.handoverAmount().toPlainString()));
    notifications.close("SHIFT_HANDOVER", Long.toString(id));
    log.info("Shift handover accepted shiftId={}", id);
    return report(store.find(id).orElseThrow(), false);
  }

  /** The receiver's count differs: the shift opens again and the sender recounts (K13 §2). */
  @Transactional
  public Report rejectHandover(long id, String note) {
    String reason = tidy(note);
    if (reason == null) {
      throw new BusinessRuleException(ShiftError.REJECT_NOTE);
    }
    Stored s = handoverFor(id);
    if (!store.rejectHandover(id, s.version(), reason)) {
      throw new ConflictException(ShiftError.CHANGED);
    }
    audit.record(
        "SHIFT_HANDOVER_REJECTED",
        "SHIFT",
        Long.toString(id),
        Map.of("shiftNo", s.shiftNo(), "amount", s.handoverAmount().toPlainString()));
    notifications.close("SHIFT_HANDOVER", Long.toString(id));
    notifications.send(
        new Notice(
            "SHIFT_HANDOVER_REPLY",
            Notice.Severity.WARNING,
            "Handover rejected",
            "Shift " + s.shiftNo() + " is open again: recount the cash and close it.",
            Set.of(OWNER_ROLE),
            s.userId(),
            "SHIFT",
            Long.toString(id),
            currentUser.id()));
    log.info("Shift handover rejected shiftId={}", id);
    return report(store.find(id).orElseThrow(), false);
  }

  @Transactional
  public Report verify(long id) {
    Stored s = store.lock(id).orElseThrow(NotFoundException::new);
    long me = currentUser.id();
    if (s.userId() == me) {
      throw new PermissionDeniedException(ShiftError.VERIFY_OWN);
    }
    requireMove(s, ShiftStatus.VERIFIED);
    if (!store.verify(id, s.version(), s.status(), me, LocalDateTime.now(clock))) {
      throw new ConflictException(ShiftError.CHANGED);
    }
    audit.record("SHIFT_VERIFIED", "SHIFT", Long.toString(id), Map.of("shiftNo", s.shiftNo()));
    log.info("Shift verified shiftId={}", id);
    return report(store.find(id).orElseThrow(), true);
  }

  @Transactional(readOnly = true)
  public List<Row> mine() {
    List<Stored> list = store.ofUser(currentUser.id());
    Map<Long, String> names = names(list);
    return list.stream().map(s -> row(s, names)).toList();
  }

  /** The cashier, the person it was handed to, or anyone with {@code shift.report}. */
  @Transactional(readOnly = true)
  public Report report(long id) {
    Stored s = store.find(id).orElseThrow(NotFoundException::new);
    long me = currentUser.id();
    boolean reporter = currentUser.has(Permissions.SHIFT_REPORT);
    if (!reporter && s.userId() != me && !Objects.equals(s.handoverTo(), me)) {
      throw new PermissionDeniedException(ShiftError.NOT_YOURS);
    }
    return report(s, reporter);
  }

  @Transactional(readOnly = true)
  public Register register(LocalDate from, LocalDate to) {
    checkRange(from, to);
    List<Stored> list = store.register(from, to);
    Map<Long, String> names = names(list);
    LocalDate weekAgo = businessDate.today().minusDays(6);
    List<Stored> shortOnes =
        list.stream()
            .filter(s -> s.difference() != null && s.difference().signum() < 0)
            .filter(s -> !s.businessDate().isBefore(weekAgo))
            .toList();
    List<PaymentStore.Line> outside = payments.outsideShifts(from, to);
    return new Register(
        list.stream().map(s -> row(s, names)).toList(),
        (int) list.stream().filter(s -> s.status() == ShiftStatus.OPEN).count(),
        (int) list.stream().filter(s -> s.status() == ShiftStatus.HANDOVER_PENDING).count(),
        shortOnes.stream()
            .map(s -> s.difference().negate())
            .reduce(BigDecimal.ZERO, BigDecimal::add),
        shortOnes.size(),
        outside.size(),
        outside.stream()
            .map(l -> l.kind().isOut() ? l.amount().negate() : l.amount())
            .reduce(BigDecimal.ZERO, BigDecimal::add));
  }

  /** K13 §2 "payments outside any shift": should always be empty. */
  @Transactional(readOnly = true)
  public List<Transaction> outside(LocalDate from, LocalDate to) {
    checkRange(from, to);
    List<PaymentStore.Line> lines = payments.outsideShifts(from, to);
    Map<Long, String> names =
        userNames.of(lines.stream().map(PaymentStore.Line::userId).distinct().toList());
    return lines.stream().map(l -> transaction(l, names.getOrDefault(l.userId(), ""))).toList();
  }

  private Stored handoverFor(long id) {
    Stored s = store.lock(id).orElseThrow(NotFoundException::new);
    if (!Objects.equals(s.handoverTo(), currentUser.id())) {
      throw new PermissionDeniedException(ShiftError.NOT_YOUR_HANDOVER);
    }
    if (s.status() != ShiftStatus.HANDOVER_PENDING) {
      throw new ConflictException(ShiftError.INVALID_STATE, label(s.status()));
    }
    return s;
  }

  private static void requireMove(Stored s, ShiftStatus to) {
    if (!s.status().canMoveTo(to)) {
      throw new ConflictException(ShiftError.INVALID_STATE, label(s.status()));
    }
  }

  private static String label(ShiftStatus status) {
    return status.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
  }

  private Setup setup(long me) {
    List<CashRules.Slot> slots = slots();
    BigDecimal defaultFloat = amount(DEFAULT_FLOAT, "1000");
    Optional<Stored> accepted = store.acceptedBy(me, businessDate.today());
    BigDecimal suggested = accepted.map(Stored::handoverAmount).orElse(defaultFloat);
    String from =
        accepted
            .map(s -> userNames.of(List.of(s.userId())).getOrDefault(s.userId(), ""))
            .orElse(null);
    List<Person> people =
        userNames.holding(Permissions.SHIFT_OWN).entrySet().stream()
            .filter(e -> e.getKey() != me)
            .map(e -> new Person(e.getKey(), e.getValue()))
            .sorted((a, b) -> a.name().compareToIgnoreCase(b.name()))
            .toList();
    return new Setup(
        slots.stream().map(s -> new Slot(s.name(), s.startHour(), s.endHour())).toList(),
        CashRules.slotAt(slots, LocalDateTime.now(clock).getHour()).name(),
        denominations(),
        defaultFloat,
        amount(TOLERANCE, "50"),
        suggested,
        from,
        people);
  }

  private Report report(Stored s, boolean reporter) {
    List<PaymentStore.Line> lines = payments.forShift(s.id());
    Map<Long, String> names = names(List.of(s));
    boolean canVerify =
        reporter && s.userId() != currentUser.id() && s.status().canMoveTo(ShiftStatus.VERIFIED);
    return new Report(
        row(s, names),
        s.closeNote(),
        s.handoverNote(),
        store.count(s.id(), "OPENING"),
        store.count(s.id(), "CLOSING"),
        summary(s, lines),
        lines.stream().map(l -> transaction(l, null)).toList(),
        canVerify);
  }

  static Summary summaryOf(BigDecimal openingFloat, List<PaymentStore.Line> lines) {
    List<ModeTotal> byMode = new ArrayList<>();
    BigDecimal collected = BigDecimal.ZERO.setScale(2);
    BigDecimal refunded = BigDecimal.ZERO.setScale(2);
    BigDecimal online = BigDecimal.ZERO.setScale(2);
    BigDecimal cashIn = BigDecimal.ZERO.setScale(2);
    BigDecimal cashOut = BigDecimal.ZERO.setScale(2);
    for (PaymentMode mode : PaymentMode.values()) {
      BigDecimal in = BigDecimal.ZERO.setScale(2);
      BigDecimal out = BigDecimal.ZERO.setScale(2);
      for (PaymentStore.Line l : lines) {
        if (l.mode() == mode) {
          if (l.kind().isOut()) {
            out = out.add(l.amount());
          } else {
            in = in.add(l.amount());
          }
        }
      }
      byMode.add(new ModeTotal(mode, in, out, in.subtract(out)));
      collected = collected.add(in);
      refunded = refunded.add(out);
      if (mode == PaymentMode.CASH) {
        cashIn = in;
        cashOut = out;
      } else {
        online = online.add(in.subtract(out));
      }
    }
    int refunds = (int) lines.stream().filter(l -> l.kind() == PaymentKind.REFUND).count();
    return new Summary(
        byMode,
        collected,
        refunded,
        online,
        CashRules.expectedCash(openingFloat, cashIn, cashOut),
        lines.size() - refunds,
        refunds);
  }

  private static Summary summary(Stored s, List<PaymentStore.Line> lines) {
    return summaryOf(s.openingFloat(), lines);
  }

  private static Transaction transaction(PaymentStore.Line l, String userName) {
    return new Transaction(
        l.paidAt(),
        l.receiptNo(),
        l.source(),
        l.kind(),
        l.mode(),
        l.amount(),
        l.reference(),
        userName);
  }

  private Map<Long, String> names(Collection<Stored> shifts) {
    Set<Long> ids = new HashSet<>();
    for (Stored s : shifts) {
      ids.add(s.userId());
      if (s.handoverTo() != null) {
        ids.add(s.handoverTo());
      }
      if (s.verifiedBy() != null) {
        ids.add(s.verifiedBy());
      }
    }
    return ids.isEmpty() ? Map.of() : userNames.of(ids);
  }

  private static Row row(Stored s, Map<Long, String> names) {
    return new Row(
        s.id(),
        s.shiftNo(),
        s.userId(),
        names.getOrDefault(s.userId(), ""),
        s.counter(),
        s.slotName(),
        s.businessDate(),
        s.startedAt(),
        s.closedAt(),
        s.openingFloat(),
        s.expectedCash(),
        s.countedCash(),
        s.difference(),
        s.handoverTo(),
        s.handoverTo() == null ? null : names.getOrDefault(s.handoverTo(), ""),
        s.handoverAmount(),
        s.handoverAcceptedAt(),
        s.status(),
        s.verifiedBy() == null ? null : names.getOrDefault(s.verifiedBy(), ""),
        s.version());
  }

  /** Pharmacy staff work the pharmacy counter; everyone else, the Owner included, the main one. */
  private Counter counterOf() {
    return currentUser.has(Permissions.PHARMACY_BILL)
            && !currentUser.has(Permissions.HOSPITAL_CLOSING)
        ? Counter.PHARMACY
        : Counter.MAIN;
  }

  private List<Integer> denominations() {
    return CashRules.denominations(settings.text(DENOMINATIONS).orElse(null));
  }

  private List<CashRules.Slot> slots() {
    return CashRules.slots(settings.text(SLOTS).orElse(null));
  }

  private BigDecimal amount(String key, String fallback) {
    return settings
        .amount(key)
        .orElse(new BigDecimal(fallback))
        .setScale(2, java.math.RoundingMode.HALF_UP);
  }

  private static Map<Integer, Integer> safe(Map<Integer, Integer> count) {
    return count == null ? Map.of() : count;
  }

  private static String tidy(String note) {
    if (note == null || note.isBlank()) {
      return null;
    }
    String t = note.strip().replaceAll("\\s+", " ");
    return t.length() > MAX_NOTE ? t.substring(0, MAX_NOTE) : t;
  }

  private static void checkRange(LocalDate from, LocalDate to) {
    if (from == null
        || to == null
        || to.isBefore(from)
        || ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
      throw new BusinessRuleException(ShiftError.BAD_RANGE);
    }
  }
}
