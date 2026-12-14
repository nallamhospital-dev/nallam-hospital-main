package com.nallam.hms.pharmacy.application;

import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.pharmacy.domain.PharmacyError;
import com.nallam.hms.pharmacy.infrastructure.SaleStore;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The daily blind count (K10 §9, [CLIENT]): the fast movers are counted without seeing the system
 * figure. A shortage alerts the Admin and Owner and waits for review. Counts never change stock;
 * fixes go through Stock Corrections.
 */
@Service
public class StockCounts {

  public record CountInput(long itemId, BigDecimal counted, String remark) {}

  private static final int DAYS_OF_SALES = 30;

  private final SaleStore store;
  private final Sales sales;
  private final StockLedger ledger;
  private final StockCatalog catalog;
  private final SettingsReader settings;
  private final BusinessDateService businessDate;
  private final NotificationService notifications;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final Clock clock;

  StockCounts(
      SaleStore store,
      Sales sales,
      StockLedger ledger,
      StockCatalog catalog,
      SettingsReader settings,
      BusinessDateService businessDate,
      NotificationService notifications,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      Clock clock) {
    this.store = store;
    this.sales = sales;
    this.ledger = ledger;
    this.catalog = catalog;
    this.settings = settings;
    this.businessDate = businessDate;
    this.notifications = notifications;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public PharmacyViews.Count today() {
    LocalDate day = businessDate.today();
    return store
        .count(day)
        .map(this::view)
        .orElseGet(
            () ->
                new PharmacyViews.Count(
                    day, null, "OPEN", null, null, null, suggested(day), List.of()));
  }

  @Transactional(readOnly = true)
  public List<PharmacyViews.Count> waiting() {
    return store.countsWaiting().stream().map(this::view).toList();
  }

  @Transactional
  public PharmacyViews.Count submit(List<CountInput> input) {
    LocalDate day = businessDate.today();
    if (store.count(day).isPresent()) {
      throw new ConflictException(PharmacyError.COUNT_DONE);
    }
    if (input == null || input.isEmpty()) {
      throw new BusinessRuleException(PharmacyError.COUNT_LINE, "Count", "enter at least one item");
    }
    long place = sales.pharmacy();
    Map<Long, List<StockLedger.Balance>> shelf =
        ledger.balancesAt(place).stream()
            .collect(Collectors.groupingBy(StockLedger.Balance::itemId));
    Map<Long, StockCatalog.ItemRef> items =
        catalog.items(input.stream().map(CountInput::itemId).toList()).stream()
            .collect(Collectors.toMap(StockCatalog.ItemRef::id, Function.identity()));
    List<SaleStore.CountLine> lines = new ArrayList<>();
    BigDecimal shortage = BigDecimal.ZERO;
    Set<Long> seen = new HashSet<>();
    for (CountInput c : input) {
      StockCatalog.ItemRef item = items.get(c.itemId());
      if (item == null || !seen.add(c.itemId())) {
        throw new BusinessRuleException(PharmacyError.COUNT_LINE, "Item", "count each item once");
      }
      if (c.counted() == null
          || c.counted().signum() < 0
          || c.counted().stripTrailingZeros().scale() > 0) {
        throw new BusinessRuleException(
            PharmacyError.COUNT_LINE, item.name(), "enter a whole number counted");
      }
      List<StockLedger.Balance> bs = shelf.getOrDefault(item.id(), List.of());
      BigDecimal expected =
          bs.stream().map(StockLedger.Balance::qty).reduce(BigDecimal.ZERO, BigDecimal::add);
      BigDecimal diff = c.counted().subtract(expected);
      String remark = Sales.tidy(c.remark(), 200);
      if (diff.signum() != 0 && remark == null) {
        throw new BusinessRuleException(
            PharmacyError.COUNT_LINE, item.name(), "say why the count differs");
      }
      BigDecimal unit =
          bs.stream()
              .map(b -> b.purchaseRate() != null ? b.purchaseRate() : b.mrp())
              .filter(java.util.Objects::nonNull)
              .findFirst()
              .orElse(BigDecimal.ZERO);
      BigDecimal value = diff.multiply(unit).setScale(2, RoundingMode.HALF_UP);
      if (diff.signum() < 0) {
        shortage = shortage.add(value.negate());
      }
      lines.add(
          new SaleStore.CountLine(
              item.id(), item.name(), expected, c.counted(), diff, value, remark));
    }
    boolean short_ = lines.stream().anyMatch(l -> l.difference().signum() < 0);
    String status = short_ ? "SUBMITTED" : "CLOSED";
    long id =
        store.insertCount(day, status, shortage, LocalDateTime.now(clock), currentUser.id(), lines);
    audit.record(
        "PHARMACY_COUNT",
        "PHARMACY_COUNT",
        Long.toString(id),
        Map.of("items", lines.size(), "shortage", shortage.toPlainString()));
    if (short_) {
      notifications.send(
          Notice.toRoles(
                  "PHARMACY_COUNT_SHORTAGE",
                  Notice.Severity.WARNING,
                  "Pharmacy count shortage · ₹" + shortage.toPlainString(),
                  "Today's pharmacy count found less stock than the system. Please review it.",
                  Set.of("SUPER_ADMIN", "ADMIN"))
              .about("PHARMACY_COUNT", Long.toString(id))
              .by(currentUser.id()));
    }
    return view(store.count(day).orElseThrow());
  }

  @Transactional
  public PharmacyViews.Count review(long id, String noteText) {
    String note = Sales.tidy(noteText, 200);
    if (note == null) {
      throw new BusinessRuleException(PharmacyError.REASON);
    }
    SaleStore.Count c = store.lockCount(id).orElseThrow(NotFoundException::new);
    if (!"SUBMITTED".equals(c.status())) {
      throw new ConflictException(PharmacyError.COUNT_STATE, c.status().toLowerCase());
    }
    store.review(id, currentUser.id(), LocalDateTime.now(clock), note);
    notifications.close("PHARMACY_COUNT_SHORTAGE", Long.toString(id));
    audit.record("PHARMACY_COUNT_REVIEWED", "PHARMACY_COUNT", Long.toString(id), Map.of());
    return view(store.lockCount(id).orElseThrow());
  }

  /** The day's list: the best sellers of the last 30 days, then other stocked items. */
  private List<PharmacyViews.CountItem> suggested(LocalDate day) {
    long place = sales.pharmacy();
    int size = settings.amount("pharmacy.countItems").map(BigDecimal::intValue).orElse(15);
    Map<Long, BigDecimal> sold = ledger.outflow(place, day.minusDays(DAYS_OF_SALES), day);
    List<Long> ids =
        new ArrayList<>(
            sold.entrySet().stream()
                .sorted(Map.Entry.<Long, BigDecimal>comparingByValue(Comparator.reverseOrder()))
                .map(Map.Entry::getKey)
                .toList());
    ledger.balancesAt(place).stream()
        .filter(b -> b.qty().signum() > 0)
        .map(StockLedger.Balance::itemId)
        .distinct()
        .filter(id -> !ids.contains(id))
        .forEach(ids::add);
    List<Long> chosen = ids.stream().limit(Math.max(1, size)).toList();
    Map<Long, StockCatalog.ItemRef> items =
        catalog.items(chosen).stream()
            .collect(Collectors.toMap(StockCatalog.ItemRef::id, Function.identity()));
    return chosen.stream()
        .map(items::get)
        .filter(java.util.Objects::nonNull)
        .map(i -> new PharmacyViews.CountItem(i.id(), i.name(), i.unit()))
        .toList();
  }

  private PharmacyViews.Count view(SaleStore.Count c) {
    return new PharmacyViews.Count(
        c.businessDate(),
        c.id(),
        c.status(),
        c.shortageValue(),
        userNames.of(List.of(c.createdBy())).get(c.createdBy()),
        c.reviewNote(),
        List.of(),
        store.countLines(c.id()).stream()
            .map(
                l ->
                    new PharmacyViews.CountLine(
                        l.itemId(),
                        l.itemName(),
                        l.expected(),
                        l.counted(),
                        l.difference(),
                        l.value(),
                        l.remark()))
            .toList());
  }
}
