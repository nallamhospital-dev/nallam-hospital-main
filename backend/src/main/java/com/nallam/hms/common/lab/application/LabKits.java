package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.infrastructure.LabStockStore;
import com.nallam.hms.common.lab.infrastructure.LabStockStore.Drawn;
import com.nallam.hms.common.lab.infrastructure.LabStockStore.NewUse;
import com.nallam.hms.common.lab.infrastructure.LabStockStore.Short;
import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.LabItemCatalog;
import com.nallam.hms.masters.api.LabItemCatalog.Kit;
import com.nallam.hms.masters.api.LabItemCatalog.LabItem;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kits used up by the lab's work (LR-19, slice L3a). A test is never stopped by the stock record:
 * what the ledger cannot cover is kept as used "without stock on record" until a confirmed delivery
 * or a count settles it. The ledger itself never goes below zero.
 */
@Component
public class LabKits {

  static final String PLACE = "LAB";
  static final String REF_TYPE = "LAB_KIT_USE";
  private static final Logger log = LoggerFactory.getLogger(LabKits.class);

  private final LabStockStore store;
  private final LabItemCatalog items;
  private final StockCatalog places;
  private final StockLedger ledger;
  private final NotificationService notifications;
  private final BusinessDateService businessDate;
  private final CurrentUser currentUser;
  private final Clock clock;

  LabKits(
      LabStockStore store,
      LabItemCatalog items,
      StockCatalog places,
      StockLedger ledger,
      NotificationService notifications,
      BusinessDateService businessDate,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.items = items;
    this.places = places;
    this.ledger = ledger;
    this.notifications = notifications;
    this.businessDate = businessDate;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  private record Need(LabItem item, BigDecimal qty, Long orderItemId) {}

  /** A tube was drawn: the kits of its tests and one tube of its type are used. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void drawn(String tubeCode) {
    List<Drawn> tests = store.drawn(tubeCode);
    if (tests.isEmpty()) {
      return;
    }
    Map<Long, LabItem> byId =
        items.labItems().stream().collect(Collectors.toMap(LabItem::id, Function.identity()));
    Map<Long, List<Kit>> kits = items.kits().stream().collect(Collectors.groupingBy(Kit::tariffId));
    List<Need> needs = new ArrayList<>();
    for (Drawn t : tests) {
      for (Kit k : kits.getOrDefault(t.tariffId(), List.of())) {
        needs.add(new Need(byId.get(k.itemId()), k.qty(), t.orderItemId()));
      }
    }
    String container = tests.getFirst().container();
    byId.values().stream()
        .filter(i -> i.active() && container.equals(i.container()))
        .min(Comparator.comparingLong(LabItem::id))
        .ifPresent(i -> needs.add(new Need(i, BigDecimal.ONE, null)));
    // Always in item order, so two people drawing at once cannot block each other for good.
    needs.sort(Comparator.comparingLong(n -> n.item().id()));
    for (Need n : needs) {
      use(n.item(), n.qty(), "TEST", n.orderItemId(), tests.getFirst().sampleId(), null);
    }
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void rejected(long sampleId) {
    store.relabelRepeat(sampleId);
  }

  /** Records the use and takes what the ledger has. */
  @Transactional(propagation = Propagation.MANDATORY)
  void use(
      LabItem item, BigDecimal qty, String kind, Long orderItemId, Long sampleId, String note) {
    store.lockItem(item.id());
    settle(item.id());
    BigDecimal before = onRecord(item.id());
    long id =
        store.addUse(
            new NewUse(
                item.id(),
                kind,
                qty,
                BigDecimal.ZERO,
                orderItemId,
                sampleId,
                null,
                note,
                businessDate.today(),
                LocalDateTime.now(clock),
                currentUser.id()));
    BigDecimal taken =
        ledger.takeUpTo(item.id(), place(), qty, MovementType.LAB_USE, REF_TYPE, id, kind);
    BigDecimal missing = qty.subtract(taken);
    if (missing.signum() > 0) {
      store.setShort(id, missing);
      log.info("Lab stock used beyond the record itemId={} useId={}", item.id(), id);
    }
    BigDecimal ask = BigDecimal.valueOf(item.askLevel());
    if (before.compareTo(ask) > 0 && before.subtract(qty).compareTo(ask) <= 0) {
      notifications.send(
          new Notice(
              "LAB_STOCK_LOW",
              Notice.Severity.WARNING,
              "Lab stock low — " + item.name(),
              before.subtract(qty).stripTrailingZeros().toPlainString()
                  + " "
                  + item.unit()
                  + " left. Ask the store for more.",
              Set.of("LAB"),
              null,
              "ITEM",
              Long.toString(item.id()),
              currentUser.id()));
    }
  }

  /** Stock that arrived since is first taken for what was already used. */
  @Transactional(propagation = Propagation.MANDATORY)
  void settle(long itemId) {
    for (Short s : store.openShorts(itemId)) {
      BigDecimal taken =
          ledger.takeUpTo(
              itemId, place(), s.qty(), MovementType.LAB_USE, REF_TYPE, s.useId(), "Settled");
      if (taken.signum() == 0) {
        return;
      }
      store.setShort(s.useId(), s.qty().subtract(taken));
    }
  }

  /**
   * Stock in the lab less what was used beyond the record; below zero when the record is behind.
   */
  BigDecimal onRecord(long itemId) {
    return store.openShorts(itemId).stream()
        .map(Short::qty)
        .reduce(ledger.available(itemId, place()), BigDecimal::subtract);
  }

  long place() {
    return places.place(PLACE).orElseThrow().id();
  }
}
