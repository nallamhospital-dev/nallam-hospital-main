package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.domain.LabError;
import com.nallam.hms.common.lab.domain.LabStockRules;
import com.nallam.hms.common.lab.domain.LabStockRules.Totals;
import com.nallam.hms.common.lab.infrastructure.LabStockStore;
import com.nallam.hms.common.lab.infrastructure.LabStockStore.CountLine;
import com.nallam.hms.common.lab.infrastructure.LabStockStore.NewUse;
import com.nallam.hms.common.lab.infrastructure.LabStockStore.OpenPack;
import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.common.stock.api.StockLedger.Balance;
import com.nallam.hms.masters.api.LabItemCatalog;
import com.nallam.hms.masters.api.LabItemCatalog.Kit;
import com.nallam.hms.masters.api.LabItemCatalog.LabItem;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lab Stock: the shelf, QC, wastage, open packs, blind counts and used vs billed (slice L3a). */
@Service
public class LabStock {

  private static final String REF_TYPE = "LAB_COUNT";
  private static final int EXPIRING_DAYS = 30;
  private static final int MAX_DAYS = 92;
  private static final int MAX_LOG = 500;
  private static final int MAX_COUNTS = 50;
  private static final BigDecimal DEFAULT_TOLERANCE = new BigDecimal("2");

  public enum UseKind {
    QC,
    REPEAT,
    WASTAGE
  }

  public record Lot(
      long batchId,
      String batchNo,
      LocalDate expiryDate,
      BigDecimal qty,
      boolean expired,
      boolean expiring,
      boolean quarantined) {}

  /**
   * @param qty usable units less what was used beyond the record; may be below zero
   * @param unrecorded used without stock on record, not yet settled
   */
  public record Shelf(
      LabItem item,
      BigDecimal qty,
      BigDecimal unrecorded,
      List<Lot> lots,
      LocalDate openUseBy,
      boolean open,
      boolean openPast,
      LocalDate lastCounted) {}

  public record UseLine(
      long id,
      String item,
      String unit,
      String kind,
      BigDecimal qty,
      BigDecimal unrecorded,
      String tube,
      String note,
      LocalDateTime at,
      String by) {}

  public record CountItem(String item, String unit, BigDecimal system, BigDecimal counted) {}

  public record CountView(
      long id,
      LocalDate day,
      String status,
      LocalDateTime countedAt,
      String countedBy,
      String reviewedBy,
      String reviewNote,
      List<CountItem> lines) {}

  public record Used(
      long itemId,
      String item,
      String unit,
      Totals totals,
      BigDecimal consumed,
      BigDecimal unexplained,
      BigDecimal efficiency) {}

  public record Counted(long itemId, BigDecimal qty) {}

  private final LabStockStore store;
  private final LabKits kits;
  private final LabItemCatalog items;
  private final StockLedger ledger;
  private final LabSigning people;
  private final SettingsReader settings;
  private final NotificationService notifications;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  LabStock(
      LabStockStore store,
      LabKits kits,
      LabItemCatalog items,
      StockLedger ledger,
      LabSigning people,
      SettingsReader settings,
      NotificationService notifications,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.kits = kits;
    this.items = items;
    this.ledger = ledger;
    this.people = people;
    this.settings = settings;
    this.notifications = notifications;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<Shelf> shelf() {
    LocalDate today = businessDate.today();
    Map<Long, List<Balance>> lots =
        ledger.balancesAt(kits.place()).stream().collect(Collectors.groupingBy(Balance::itemId));
    Map<Long, BigDecimal> shorts = store.shorts();
    Map<Long, OpenPack> open =
        store.openPacks().stream().collect(Collectors.toMap(OpenPack::itemId, p -> p, (a, b) -> a));
    Map<Long, LocalDate> counted = store.lastCounted();
    List<Shelf> out = new ArrayList<>();
    for (LabItem i : items.labItems()) {
      List<Lot> own =
          lots.getOrDefault(i.id(), List.of()).stream().map(b -> lot(b, today)).toList();
      BigDecimal unrecorded = shorts.getOrDefault(i.id(), BigDecimal.ZERO);
      if (!i.active() && own.isEmpty() && unrecorded.signum() == 0) {
        continue;
      }
      BigDecimal usable =
          own.stream()
              .filter(l -> !l.expired() && !l.quarantined())
              .map(Lot::qty)
              .reduce(BigDecimal.ZERO, BigDecimal::add);
      OpenPack p = open.get(i.id());
      out.add(
          new Shelf(
              i,
              usable.subtract(unrecorded),
              unrecorded,
              own,
              p == null ? null : p.useBy(),
              p != null,
              p != null && p.useBy() != null && p.useBy().isBefore(today),
              counted.get(i.id())));
    }
    return out;
  }

  private static Lot lot(Balance b, LocalDate today) {
    boolean expired = b.expiryDate() != null && !b.expiryDate().isAfter(today);
    return new Lot(
        b.batchId(),
        b.batchNo(),
        b.expiryDate(),
        b.qty(),
        expired,
        !expired
            && b.expiryDate() != null
            && !b.expiryDate().isAfter(today.plusDays(EXPIRING_DAYS)),
        b.quarantined());
  }

  /** Typed use must be on record; only a patient's test may go beyond it. */
  @Transactional
  public List<Shelf> use(long itemId, BigDecimal qty, UseKind kind, String noteText) {
    LabItem item = item(itemId);
    String note = LabResults.tidy(noteText, 200);
    if (!LabStockRules.validQty(qty)) {
      throw new BusinessRuleException(LabError.STOCK_QTY);
    }
    if (kind == UseKind.WASTAGE && note == null) {
      throw new BusinessRuleException(LabError.STOCK_NOTE);
    }
    store.lockItem(itemId);
    kits.settle(itemId);
    enough(itemId, qty);
    kits.use(item, qty, kind.name(), null, null, note);
    audit.record(
        "LAB_STOCK_USED",
        "ITEM",
        Long.toString(itemId),
        Map.of("kind", kind.name(), "qty", qty.toPlainString()));
    return shelf();
  }

  /** Opening finishes the pack before it; a QC vial is used up when it is opened. */
  @Transactional
  public List<Shelf> open(long itemId) {
    LabItem item = item(itemId);
    boolean qc = "QC".equals(item.kind());
    if (!qc && item.openDays() == null) {
      throw new BusinessRuleException(LabError.STOCK_NOT_OPENED, item.name());
    }
    store.lockItem(itemId);
    kits.settle(itemId);
    StockLedger.BatchStock lot =
        ledger.suggestFefo(itemId, kits.place(), BigDecimal.ONE).stream()
            .findFirst()
            .orElseThrow(() -> new ConflictException(LabError.STOCK_SHORT, "0"));
    LocalDate useBy = LabStockRules.useBy(businessDate.today(), item.openDays(), lot.expiryDate());
    store.open(itemId, lot.batchId(), useBy, LocalDateTime.now(clock), currentUser.id());
    if (qc) {
      enough(itemId, BigDecimal.ONE);
      kits.use(item, BigDecimal.ONE, UseKind.QC.name(), null, null, "Vial opened");
    }
    audit.record(
        "LAB_PACK_OPENED", "ITEM", Long.toString(itemId), Map.of("batchId", lot.batchId()));
    return shelf();
  }

  @Transactional
  public List<Shelf> discardExpired(long itemId, long batchId) {
    item(itemId);
    store.lockItem(itemId);
    LocalDate today = businessDate.today();
    Balance b =
        ledger.balancesAt(kits.place()).stream()
            .filter(x -> x.batchId() == batchId && x.itemId() == itemId)
            .filter(x -> x.expiryDate() != null && !x.expiryDate().isAfter(today))
            .findFirst()
            .orElseThrow(() -> new ConflictException(LabError.STOCK_LOT));
    long id =
        store.addUse(
            new NewUse(
                itemId,
                "EXPIRED",
                b.qty(),
                BigDecimal.ZERO,
                null,
                null,
                null,
                "Lot " + b.batchNo(),
                today,
                LocalDateTime.now(clock),
                currentUser.id()));
    ledger.move(
        new StockLedger.Move(
            itemId,
            batchId,
            kits.place(),
            MovementType.EXPIRY,
            null,
            b.qty(),
            LabKits.REF_TYPE,
            id,
            "Expired in the lab"));
    audit.record(
        "LAB_STOCK_DISCARDED",
        "ITEM",
        Long.toString(itemId),
        Map.of("batchId", batchId, "qty", b.qty().toPlainString()));
    return shelf();
  }

  /**
   * The blind count: what is on the shelf is the truth. The ledger is set to it, everything used
   * beyond the record is settled, and a shortage above the tolerance goes to the owner.
   */
  @Transactional
  public List<CountView> count(List<Counted> in) {
    if (in == null || in.isEmpty()) {
      throw new BusinessRuleException(LabError.COUNT_EMPTY);
    }
    Set<Long> seen = new HashSet<>();
    for (Counted c : in) {
      if (!seen.add(c.itemId())
          || c.qty() == null
          || c.qty().signum() != 0 && !LabStockRules.validQty(c.qty())) {
        throw new BusinessRuleException(LabError.STOCK_QTY);
      }
    }
    LocalDate today = businessDate.today();
    LocalDateTime now = LocalDateTime.now(clock);
    long countId = store.addCount(today, now, currentUser.id());
    BigDecimal tolerance = settings.amount("lab.kitVarianceTolerance").orElse(DEFAULT_TOLERANCE);
    List<String> missing = new ArrayList<>();
    for (Counted c : in.stream().sorted(Comparator.comparingLong(Counted::itemId)).toList()) {
      LabItem item = item(c.itemId());
      store.lockItem(c.itemId());
      BigDecimal system = kits.onRecord(c.itemId());
      store.openShorts(c.itemId()).forEach(s -> store.setShort(s.useId(), BigDecimal.ZERO));
      setTo(item, c.qty(), countId);
      store.addCountLine(new CountLine(countId, c.itemId(), system, c.qty()));
      BigDecimal loss = system.subtract(c.qty());
      if (loss.signum() != 0) {
        store.addUse(
            new NewUse(
                c.itemId(),
                "COUNT",
                loss,
                BigDecimal.ZERO,
                null,
                null,
                countId,
                null,
                today,
                now,
                currentUser.id()));
      }
      if (loss.compareTo(tolerance) > 0) {
        missing.add(item.name() + ": " + plain(loss) + " " + item.unit() + " missing");
      }
    }
    if (!missing.isEmpty()) {
      store.submit(countId);
      notifications.send(
          new Notice(
              "LAB_COUNT_SHORT",
              Notice.Severity.CRITICAL,
              "Lab stock shortage in count",
              cut(String.join("; ", missing)) + ". Check for tests run without a bill.",
              Set.of("SUPER_ADMIN"),
              null,
              REF_TYPE,
              Long.toString(countId),
              currentUser.id()));
    }
    audit.record(
        "LAB_COUNT_SUBMITTED",
        REF_TYPE,
        Long.toString(countId),
        Map.of("items", in.size(), "short", missing.size()));
    return counts();
  }

  /** Shortages come off the oldest lots; extra units join the newest lot the lab had. */
  private void setTo(LabItem item, BigDecimal counted, long countId) {
    long place = kits.place();
    List<Balance> lots =
        ledger.balancesAt(place).stream().filter(b -> b.itemId() == item.id()).toList();
    BigDecimal have = lots.stream().map(Balance::qty).reduce(BigDecimal.ZERO, BigDecimal::add);
    BigDecimal off = have.subtract(counted);
    for (Balance b : lots) {
      if (off.signum() <= 0) {
        break;
      }
      BigDecimal take = b.qty().min(off);
      adjust(item.id(), b.batchId(), null, take, countId);
      off = off.subtract(take);
    }
    if (off.signum() < 0) {
      long batch =
          lots.isEmpty()
              ? ledger
                  .history(
                      new StockLedger.HistoryFilter(
                          LocalDate.of(2000, 1, 1), businessDate.today(), place, item.id(), null),
                      0,
                      1)
                  .stream()
                  .findFirst()
                  .orElseThrow(() -> new ConflictException(LabError.COUNT_NO_LOT, item.name()))
                  .batchId()
              : lots.getLast().batchId();
      adjust(item.id(), batch, off.negate(), null, countId);
    }
  }

  private void adjust(long itemId, long batchId, BigDecimal in, BigDecimal out, long countId) {
    ledger.move(
        new StockLedger.Move(
            itemId,
            batchId,
            kits.place(),
            MovementType.ADJUSTMENT,
            in,
            out,
            REF_TYPE,
            countId,
            "Lab count"));
  }

  @Transactional
  public List<CountView> review(long countId, String noteText) {
    String note = LabResults.tidy(noteText, 300);
    if (note == null) {
      throw new BusinessRuleException(LabError.STOCK_NOTE);
    }
    if (!store.review(countId, note, LocalDateTime.now(clock), currentUser.id())) {
      throw new ConflictException(LabError.COUNT_REVIEWED);
    }
    audit.record("LAB_COUNT_REVIEWED", REF_TYPE, Long.toString(countId), Map.of("note", note));
    notifications.close("LAB_COUNT_SHORT", Long.toString(countId));
    return counts();
  }

  /** The system figure is shown only after the count is in, so a count stays honest. */
  @Transactional(readOnly = true)
  public List<CountView> counts() {
    List<LabStockStore.Count> rows = store.counts(MAX_COUNTS);
    Map<Long, List<CountLine>> lines =
        store.countLines(rows.stream().map(LabStockStore.Count::id).toList()).stream()
            .collect(Collectors.groupingBy(CountLine::countId));
    Map<Long, LabItem> byId = byId();
    Set<Long> ids = new HashSet<>();
    rows.forEach(
        c -> {
          ids.add(c.countedBy());
          if (c.reviewedBy() != null) {
            ids.add(c.reviewedBy());
          }
        });
    Map<Long, String> names = people.names(ids);
    return rows.stream()
        .map(
            c ->
                new CountView(
                    c.id(),
                    c.day(),
                    c.status(),
                    c.countedAt(),
                    names.get(c.countedBy()),
                    c.reviewedBy() == null ? null : names.get(c.reviewedBy()),
                    c.reviewNote(),
                    lines.getOrDefault(c.id(), List.of()).stream()
                        .map(
                            l ->
                                new CountItem(
                                    byId.get(l.itemId()).name(),
                                    byId.get(l.itemId()).unit(),
                                    l.system(),
                                    l.counted()))
                        .toList()))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<UseLine> uses(LocalDate from, LocalDate to) {
    range(from, to);
    List<LabStockStore.Use> rows = store.uses(from, to, MAX_LOG);
    Map<Long, LabItem> byId = byId();
    Map<Long, String> names =
        people.names(rows.stream().map(LabStockStore.Use::by).collect(Collectors.toSet()));
    return rows.stream()
        .map(
            u ->
                new UseLine(
                    u.id(),
                    byId.get(u.itemId()).name(),
                    byId.get(u.itemId()).unit(),
                    u.kind(),
                    u.qty(),
                    u.shortQty(),
                    u.tube(),
                    u.note(),
                    u.at(),
                    names.get(u.by())))
        .toList();
  }

  /** LR-19, source §16.9: units billed, run and really used, per item. */
  @Transactional(readOnly = true)
  public List<Used> usedVsBilled(LocalDate from, LocalDate to) {
    range(from, to);
    Map<Long, Long> billed = store.testsBilled(from, to);
    Map<Long, Long> run = store.testsRun(from, to);
    Map<String, long[]> tubes = store.tubes(from, to);
    Map<Long, Map<String, BigDecimal>> used = store.totals(from, to);
    Map<Long, List<Kit>> byItem = items.kits().stream().collect(Collectors.groupingBy(Kit::itemId));
    List<Used> out = new ArrayList<>();
    for (LabItem i : items.labItems()) {
      Map<String, BigDecimal> u = used.getOrDefault(i.id(), Map.of());
      BigDecimal b;
      BigDecimal r;
      if (i.container() != null) {
        long[] t = tubes.getOrDefault(i.container(), new long[2]);
        b = BigDecimal.valueOf(t[0]);
        r = BigDecimal.valueOf(t[1]);
      } else {
        b = units(byItem.get(i.id()), billed);
        r = units(byItem.get(i.id()), run);
      }
      Totals t =
          new Totals(
              b,
              r,
              of(u, "TEST"),
              of(u, "QC"),
              of(u, "REPEAT"),
              of(u, "WASTAGE").add(of(u, "EXPIRED")),
              of(u, "COUNT"));
      if (u.isEmpty() && b.signum() == 0 && r.signum() == 0) {
        continue;
      }
      out.add(
          new Used(
              i.id(),
              i.name(),
              i.unit(),
              t,
              LabStockRules.consumed(t),
              LabStockRules.unexplained(t),
              LabStockRules.efficiency(t)));
    }
    return out;
  }

  private static BigDecimal units(List<Kit> kits, Map<Long, Long> tests) {
    return kits == null
        ? BigDecimal.ZERO
        : kits.stream()
            .map(k -> k.qty().multiply(BigDecimal.valueOf(tests.getOrDefault(k.tariffId(), 0L))))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private static BigDecimal of(Map<String, BigDecimal> m, String kind) {
    return m.getOrDefault(kind, BigDecimal.ZERO);
  }

  private void enough(long itemId, BigDecimal qty) {
    BigDecimal usable =
        ledger.suggestFefo(itemId, kits.place(), null).stream()
            .map(StockLedger.BatchStock::qty)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    if (usable.compareTo(qty) < 0) {
      throw new ConflictException(LabError.STOCK_SHORT, plain(usable));
    }
  }

  private LabItem item(long id) {
    LabItem i = byId().get(id);
    if (i == null) {
      throw new BusinessRuleException(LabError.STOCK_ITEM);
    }
    return i;
  }

  private Map<Long, LabItem> byId() {
    return items.labItems().stream().collect(Collectors.toMap(LabItem::id, i -> i));
  }

  private static void range(LocalDate from, LocalDate to) {
    if (from == null
        || to == null
        || to.isBefore(from)
        || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
      throw new BusinessRuleException(LabError.RANGE);
    }
  }

  private static String plain(BigDecimal q) {
    return q.stripTrailingZeros().toPlainString();
  }

  private static String cut(String s) {
    return s.length() > 200 ? s.substring(0, 197) + "..." : s;
  }
}
