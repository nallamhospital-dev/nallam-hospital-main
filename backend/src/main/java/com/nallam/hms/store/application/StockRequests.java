package com.nallam.hms.store.application;

import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.masters.api.StockCatalog.ItemRef;
import com.nallam.hms.masters.api.StockCatalog.PlaceRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.store.domain.StoreError;
import com.nallam.hms.store.infrastructure.RequestStore;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock requests from places (K09 §4, source §11): a place asks for its own shelf; the store gives
 * all, less (with a note) or nothing (with a reason). Stock waits "On the way" until the place
 * confirms; the pharmacy and Housekeeping (named receiver) get it at once.
 */
@Service
public class StockRequests {

  static final String REF_TYPE = "REQUEST";
  static final String TRANSIT = "IN_TRANSIT";
  static final String HOUSEKEEPING = "HOUSEKEEPING";

  /** The lab asks only for lab items, and only lab items go to the lab (K11 §10). */
  static final String LAB = "LAB";

  private static final BigDecimal MAX_QTY = new BigDecimal("5000");
  private static final Set<String> OPEN = Set.of("REQUESTED", "ISSUED", "SHORT");
  private static final Logger log = LoggerFactory.getLogger(StockRequests.class);

  public record NewLine(long itemId, BigDecimal qty) {}

  public record Give(long itemId, BigDecimal qty) {}

  public record Got(long batchId, BigDecimal qty) {}

  private final RequestStore store;
  private final StockLedger ledger;
  private final StockCatalog catalog;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final Clock clock;

  StockRequests(
      RequestStore store,
      StockLedger ledger,
      StockCatalog catalog,
      NumberService numbers,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      Clock clock) {
    this.store = store;
    this.ledger = ledger;
    this.catalog = catalog;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.clock = clock;
  }

  /** The places this person may ask for and use stock at. */
  @Transactional(readOnly = true)
  public List<PlaceRef> myPlaces() {
    List<PlaceRef> out = new ArrayList<>(catalog.placesOf(currentUser.id()));
    if (currentUser.has("pharmacy.bill")) {
      catalog.place(StockCatalog.PHARMACY).filter(p -> !out.contains(p)).ifPresent(out::add);
    }
    out.removeIf(p -> LAB.equals(p.code()));
    if (currentUser.has("lab.kits") && currentUser.has("lab.work")) {
      catalog.place(LAB).ifPresent(out::add);
    }
    return out.stream()
        .filter(p -> !Set.of(StockCatalog.CENTRAL_STORE, TRANSIT).contains(p.code()))
        .toList();
  }

  @Transactional
  public StoreViews.RequestView ask(String placeCode, List<NewLine> lines, String note) {
    PlaceRef place = own(placeCode);
    if (lines == null || lines.isEmpty() || lines.size() > 50) {
      throw new BusinessRuleException(StoreError.NO_LINES);
    }
    Map<Long, ItemRef> items = items(lines.stream().map(NewLine::itemId).toList());
    Set<Long> seen = new HashSet<>();
    List<RequestStore.Line> rows = new ArrayList<>();
    int n = 1;
    for (NewLine l : lines) {
      ItemRef i = items.get(l.itemId());
      if (i == null || !i.active() || LAB.equals(i.type()) != LAB.equals(place.code())) {
        throw new BusinessRuleException(
            StoreError.REQUEST_LINE,
            n,
            LAB.equals(place.code()) ? "choose an active lab item" : "choose an active store item");
      }
      if (!seen.add(l.itemId())) {
        throw new BusinessRuleException(
            StoreError.REQUEST_LINE, n, "this item is already on the request");
      }
      if (!whole(l.qty())) {
        throw new BusinessRuleException(
            StoreError.REQUEST_LINE, n, "ask for a whole number from 1 to 5,000");
      }
      rows.add(new RequestStore.Line(n++, l.itemId(), l.qty()));
    }
    LocalDate today = businessDate.today();
    String no = numbers.next(NumberKey.STOCK_REQUEST, today);
    long id =
        store.insert(
            no,
            place.id(),
            Receiving.tidy(note, 200),
            LocalDateTime.now(clock),
            currentUser.id(),
            today,
            rows);
    audit.record(
        "STOCK_REQUESTED",
        "REQUEST",
        Long.toString(id),
        Map.of("requestNo", no, "place", place.code(), "lines", rows.size()));
    log.info("Stock requested requestId={} lines={}", id, rows.size());
    return view(id);
  }

  /** Only the person who asked, and only before the store acts. */
  @Transactional
  public StoreViews.RequestView cancel(long id) {
    RequestStore.Header h = lockOpen(id, "REQUESTED");
    if (h.requestedBy() != currentUser.id()) {
      throw new PermissionDeniedException(StoreError.NOT_YOUR_PLACE);
    }
    moveTo(h, "CANCELLED", null, null, null, null);
    audit.record(
        "STOCK_REQUEST_CANCELLED",
        "REQUEST",
        Long.toString(id),
        Map.of("requestNo", h.requestNo()));
    return view(id);
  }

  @Transactional
  public StoreViews.RequestView refuse(long id, String reason) {
    RequestStore.Header h = lockOpen(id, "REQUESTED");
    String why = Receiving.tidy(reason, 200);
    if (why == null) {
      throw new BusinessRuleException(StoreError.NOTE_NEEDED);
    }
    moveTo(h, "REJECTED", why, null, LocalDateTime.now(clock), currentUser.id());
    audit.record(
        "STOCK_REQUEST_REFUSED", "REQUEST", Long.toString(id), Map.of("requestNo", h.requestNo()));
    return view(id);
  }

  /**
   * The store gives, first expiry first, never expired or quarantined stock. Housekeeping and the
   * pharmacy take it at once; other places get it "On the way".
   */
  @Transactional
  public StoreViews.RequestView issue(long id, List<Give> gives, String note, String receiver) {
    RequestStore.Header h = lockOpen(id, "REQUESTED");
    PlaceRef place = placeById(h.locationId());
    Map<Long, BigDecimal> asked = new HashMap<>();
    store.lines(id).forEach(l -> asked.put(l.itemId(), l.askedQty()));
    boolean less = false;
    Map<Long, BigDecimal> give = new HashMap<>();
    for (Give g : gives == null ? List.<Give>of() : gives) {
      BigDecimal want = asked.get(g.itemId());
      if (want == null
          || g.qty() == null
          || g.qty().signum() < 0
          || g.qty().stripTrailingZeros().scale() > 0
          || g.qty().compareTo(want) > 0) {
        throw new BusinessRuleException(
            StoreError.REQUEST_LINE, 1, "give a whole number, at most what was asked");
      }
      give.put(g.itemId(), g.qty());
    }
    for (Map.Entry<Long, BigDecimal> a : asked.entrySet()) {
      if (give.getOrDefault(a.getKey(), BigDecimal.ZERO).compareTo(a.getValue()) < 0) {
        less = true;
      }
    }
    String answer = Receiving.tidy(note, 200);
    if (less && answer == null) {
      throw new BusinessRuleException(StoreError.NOTE_NEEDED);
    }
    if (give.values().stream().allMatch(q -> q.signum() == 0)) {
      return refuse(id, answer);
    }
    boolean direct =
        HOUSEKEEPING.equals(place.code()) || StockCatalog.PHARMACY.equals(place.code());
    String name = Receiving.tidy(receiver, 100);
    if (HOUSEKEEPING.equals(place.code()) && name == null) {
      throw new BusinessRuleException(StoreError.RECEIVER);
    }
    long from = placeId(StockCatalog.CENTRAL_STORE);
    long to = direct ? place.id() : placeId(TRANSIT);
    for (Map.Entry<Long, BigDecimal> g : give.entrySet()) {
      BigDecimal left = g.getValue();
      if (left.signum() == 0) {
        continue;
      }
      List<StockLedger.BatchStock> fefo = ledger.suggestFefo(g.getKey(), from, left);
      BigDecimal fit =
          fefo.stream().map(StockLedger.BatchStock::qty).reduce(BigDecimal.ZERO, BigDecimal::add);
      if (fit.compareTo(left) < 0) {
        throw new BusinessRuleException(
            StoreError.NOT_ENOUGH, fit.toPlainString(), left.toPlainString());
      }
      for (StockLedger.BatchStock b : fefo) {
        BigDecimal take = b.qty().min(left);
        ledger.move(
            new StockLedger.Move(
                g.getKey(),
                b.batchId(),
                from,
                MovementType.TRANSFER_OUT,
                null,
                take,
                REF_TYPE,
                id,
                h.requestNo()));
        ledger.move(
            new StockLedger.Move(
                g.getKey(),
                b.batchId(),
                to,
                MovementType.TRANSFER_IN,
                take,
                null,
                REF_TYPE,
                id,
                h.requestNo()));
        store.addIssue(id, g.getKey(), b.batchId(), take, direct ? take : null);
        left = left.subtract(take);
        if (left.signum() == 0) {
          break;
        }
      }
    }
    LocalDateTime now = LocalDateTime.now(clock);
    if (!store.move(
        h,
        direct ? "RECEIVED" : "ISSUED",
        answer,
        name,
        now,
        currentUser.id(),
        direct ? now : null,
        null)) {
      throw new ConflictException(StoreError.CHANGED);
    }
    audit.record(
        "STOCK_ISSUED",
        "REQUEST",
        Long.toString(id),
        Map.of("requestNo", h.requestNo(), "direct", direct));
    log.info("Stock issued requestId={} direct={}", id, direct);
    return view(id);
  }

  /** The place counts what arrived; anything missing stays "On the way" as SHORT for the store. */
  @Transactional
  public StoreViews.RequestView receive(long id, List<Got> got) {
    RequestStore.Header h = lockOpen(id, "ISSUED");
    own(placeById(h.locationId()).code());
    Map<Long, BigDecimal> counted = new HashMap<>();
    (got == null ? List.<Got>of() : got).forEach(g -> counted.put(g.batchId(), g.qty()));
    long transit = placeId(TRANSIT);
    boolean shortArrival = false;
    for (RequestStore.Issue i : store.issues(id)) {
      BigDecimal q = counted.getOrDefault(i.batchId(), i.issuedQty());
      if (q == null
          || q.signum() < 0
          || q.stripTrailingZeros().scale() > 0
          || q.compareTo(i.issuedQty()) > 0) {
        throw new BusinessRuleException(
            StoreError.REQUEST_LINE, 1, "count a whole number, at most what was sent");
      }
      if (q.signum() > 0) {
        ledger.move(
            new StockLedger.Move(
                i.itemId(),
                i.batchId(),
                transit,
                MovementType.TRANSFER_OUT,
                null,
                q,
                REF_TYPE,
                id,
                h.requestNo()));
        ledger.move(
            new StockLedger.Move(
                i.itemId(),
                i.batchId(),
                h.locationId(),
                MovementType.TRANSFER_IN,
                q,
                null,
                REF_TYPE,
                id,
                h.requestNo()));
      }
      store.setReceived(i.id(), q);
      shortArrival |= q.compareTo(i.issuedQty()) < 0;
    }
    if (!store.move(
        h,
        shortArrival ? "SHORT" : "RECEIVED",
        null,
        null,
        null,
        null,
        LocalDateTime.now(clock),
        currentUser.id())) {
      throw new ConflictException(StoreError.CHANGED);
    }
    audit.record(
        "STOCK_RECEIVED",
        "REQUEST",
        Long.toString(id),
        Map.of("requestNo", h.requestNo(), "short", shortArrival));
    return view(id);
  }

  /** A short arrival: the store found the rest (back to its shelf) or writes it off as lost. */
  @Transactional
  public StoreViews.RequestView resolveShort(long id, boolean found, String note) {
    RequestStore.Header h = lockOpen(id, "SHORT");
    String why = Receiving.tidy(note, 200);
    if (why == null) {
      throw new BusinessRuleException(StoreError.NOTE_NEEDED);
    }
    long transit = placeId(TRANSIT);
    long storePlace = placeId(StockCatalog.CENTRAL_STORE);
    for (RequestStore.Issue i : store.issues(id)) {
      BigDecimal missing =
          i.issuedQty().subtract(i.receivedQty() == null ? BigDecimal.ZERO : i.receivedQty());
      if (missing.signum() <= 0) {
        continue;
      }
      if (found) {
        ledger.move(
            new StockLedger.Move(
                i.itemId(),
                i.batchId(),
                transit,
                MovementType.TRANSFER_OUT,
                null,
                missing,
                REF_TYPE,
                id,
                why));
        ledger.move(
            new StockLedger.Move(
                i.itemId(),
                i.batchId(),
                storePlace,
                MovementType.RETURN,
                missing,
                null,
                REF_TYPE,
                id,
                why));
      } else {
        ledger.move(
            new StockLedger.Move(
                i.itemId(),
                i.batchId(),
                transit,
                MovementType.ADJUSTMENT,
                null,
                missing,
                REF_TYPE,
                id,
                why));
      }
    }
    moveTo(h, "RESOLVED", why, null, null, null);
    audit.record(
        "STOCK_SHORT_RESOLVED",
        "REQUEST",
        Long.toString(id),
        Map.of("requestNo", h.requestNo(), "found", found));
    return view(id);
  }

  /** {@code inbox}: everything open for the store; otherwise the person's own places. */
  @Transactional(readOnly = true)
  public List<StoreViews.RequestView> list(boolean inbox) {
    List<RequestStore.Header> rows =
        inbox
            ? store.list(null, null)
            : store.list(myPlaces().stream().map(PlaceRef::id).toList(), null);
    return rows.stream().map(h -> view(h.id())).toList();
  }

  @Transactional(readOnly = true)
  public StoreViews.RequestView view(long id) {
    RequestStore.Header h = store.find(id).orElseThrow(NotFoundException::new);
    List<RequestStore.Line> lines = store.lines(id);
    List<RequestStore.Issue> issues = store.issues(id);
    Map<Long, ItemRef> items = items(lines.stream().map(RequestStore.Line::itemId).toList());
    Map<Long, String> batches =
        ledger.batchNumbers(
            issues.stream().map(RequestStore.Issue::batchId).collect(Collectors.toSet()));
    List<Long> people = new ArrayList<>(List.of(h.requestedBy()));
    if (h.issuedBy() != null) {
      people.add(h.issuedBy());
    }
    Map<Long, String> names = userNames.of(people);
    return new StoreViews.RequestView(
        h.id(),
        h.requestNo(),
        placeById(h.locationId()).name(),
        placeById(h.locationId()).code(),
        h.status(),
        h.note(),
        h.answer(),
        h.receiverName(),
        h.requestedAt(),
        names.getOrDefault(h.requestedBy(), ""),
        h.issuedAt(),
        h.issuedBy() == null ? null : names.getOrDefault(h.issuedBy(), ""),
        h.receivedAt(),
        h.requestedBy() == currentUser.id(),
        lines.stream()
            .map(
                l ->
                    new StoreViews.RequestLine(
                        l.itemId(),
                        items.containsKey(l.itemId()) ? items.get(l.itemId()).name() : "",
                        items.containsKey(l.itemId()) ? items.get(l.itemId()).unit() : "",
                        l.askedQty()))
            .toList(),
        issues.stream()
            .map(
                i ->
                    new StoreViews.IssueLine(
                        i.batchId(),
                        items.containsKey(i.itemId()) ? items.get(i.itemId()).name() : "",
                        batches.getOrDefault(i.batchId(), ""),
                        i.issuedQty(),
                        i.receivedQty()))
            .toList());
  }

  static boolean open(String status) {
    return OPEN.contains(status);
  }

  private RequestStore.Header lockOpen(long id, String expected) {
    RequestStore.Header h = store.lock(id).orElseThrow(NotFoundException::new);
    if (!expected.equals(h.status())) {
      throw new ConflictException(
          StoreError.REQUEST_STATE, h.status().toLowerCase(Locale.ROOT).replace('_', ' '));
    }
    return h;
  }

  private void moveTo(
      RequestStore.Header h,
      String to,
      String answer,
      String receiver,
      LocalDateTime issuedAt,
      Long issuedBy) {
    if (!store.move(h, to, answer, receiver, issuedAt, issuedBy, null, null)) {
      throw new ConflictException(StoreError.CHANGED);
    }
  }

  private PlaceRef own(String code) {
    return myPlaces().stream()
        .filter(p -> p.code().equals(code))
        .findFirst()
        .orElseThrow(() -> new PermissionDeniedException(StoreError.NOT_YOUR_PLACE));
  }

  private PlaceRef placeById(long id) {
    return catalog.places().stream().filter(p -> p.id() == id).findFirst().orElseThrow();
  }

  private long placeId(String code) {
    return catalog.place(code).orElseThrow().id();
  }

  private Map<Long, ItemRef> items(List<Long> ids) {
    return catalog.items(new HashSet<>(ids)).stream()
        .collect(Collectors.toMap(ItemRef::id, Function.identity()));
  }

  private static boolean whole(BigDecimal q) {
    return q != null
        && q.signum() > 0
        && q.stripTrailingZeros().scale() <= 0
        && q.compareTo(MAX_QTY) <= 0;
  }
}
