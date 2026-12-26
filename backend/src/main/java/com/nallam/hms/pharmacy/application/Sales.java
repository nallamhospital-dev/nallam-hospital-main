package com.nallam.hms.pharmacy.application;

import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import com.nallam.hms.common.orders.api.OrderService;
import com.nallam.hms.common.payments.api.PaymentKind;
import com.nallam.hms.common.payments.api.PaymentService;
import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.common.payments.api.PaymentSource;
import com.nallam.hms.common.shifts.api.ShiftService;
import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.DoctorCatalog;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.pharmacy.domain.PharmacyError;
import com.nallam.hms.pharmacy.domain.PharmacyRules;
import com.nallam.hms.pharmacy.infrastructure.SaleStore;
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
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The pharmacy sale (K10 §2–§4): from the pharmacy shelf only, first expiry first; the bill, its
 * lines, the payment and the stock movements are saved in one transaction. No discount (D-050).
 */
@Service
public class Sales {

  public record NewLine(Long itemId, Long batchId, BigDecimal qty, Long orderItemId) {}

  public record NewSale(
      Long patientId,
      String customerName,
      String customerPhone,
      Long doctorId,
      String outsideDoctor,
      List<NewLine> lines,
      List<Part> payment) {}

  static final String REF_TYPE = "PHARMACY_SALE";
  static final String BATCH_OVERRIDE = "pharmacy.batch.override";
  private static final int EXPIRING_DAYS = 30;
  private static final int PATIENT_ROWS = 20;
  private static final Pattern PHONE = Pattern.compile("^[6-9]\\d{9}$");
  private static final Logger log = LoggerFactory.getLogger(Sales.class);

  private final SaleStore store;
  private final StockLedger ledger;
  private final StockCatalog catalog;
  private final DoctorCatalog doctors;
  private final PatientDirectory patients;
  private final PaymentService payments;
  private final ShiftService shifts;
  private final OrderService orders;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final NotificationService notifications;
  private final SettingsReader settings;
  private final Clock clock;

  Sales(
      SaleStore store,
      StockLedger ledger,
      StockCatalog catalog,
      DoctorCatalog doctors,
      PatientDirectory patients,
      PaymentService payments,
      ShiftService shifts,
      OrderService orders,
      NumberService numbers,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      NotificationService notifications,
      SettingsReader settings,
      Clock clock) {
    this.store = store;
    this.ledger = ledger;
    this.catalog = catalog;
    this.doctors = doctors;
    this.patients = patients;
    this.payments = payments;
    this.shifts = shifts;
    this.orders = orders;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.notifications = notifications;
    this.settings = settings;
    this.clock = clock;
  }

  // ---- Shelf ----------------------------------------------------------------------------------

  public long pharmacy() {
    return catalog
        .place(StockCatalog.PHARMACY)
        .map(StockCatalog.PlaceRef::id)
        .orElseThrow(() -> new ConflictException(PharmacyError.NO_PHARMACY));
  }

  @Transactional(readOnly = true)
  public List<PharmacyViews.ShelfItem> search(String q) {
    List<StockCatalog.ItemRef> items = catalog.searchItems(q, 20);
    return shelf(items.stream().map(StockCatalog.ItemRef::id).collect(Collectors.toSet()), items);
  }

  /**
   * The shelf of the medicines on a prescription, found by item and never by their printed name.
   */
  @Transactional(readOnly = true)
  public List<PharmacyViews.ShelfItem> shelfOf(Set<Long> itemIds) {
    return shelf(itemIds, catalog.items(itemIds));
  }

  /** The patient's latest sales and what all of them come to (patient profile). */
  @Transactional(readOnly = true)
  public PharmacyViews.PatientSales ofPatient(long patientId) {
    SaleStore.Totals t = store.patientTotals(patientId);
    return new PharmacyViews.PatientSales(
        t.sales(),
        t.billed(),
        t.balance(),
        store.ofPatient(patientId, PATIENT_ROWS).stream().map(Sales::row).toList());
  }

  /** A hospital sticker carries the batch number (that batch); else the item code or name. */
  @Transactional(readOnly = true)
  public Optional<PharmacyViews.Scan> scan(String code) {
    String c = code == null ? "" : code.strip();
    if (c.isEmpty()) {
      return Optional.empty();
    }
    LocalDate today = businessDate.today();
    // One number can be on an expired and a good batch: the one that may be sold comes first.
    Optional<StockLedger.Balance> batch =
        ledger.balancesAt(pharmacy()).stream()
            .filter(b -> b.batchNo().equalsIgnoreCase(c) && b.qty().signum() > 0)
            .min(Comparator.comparing(b -> !sellable(b, today)));
    if (batch.isPresent()) {
      List<StockCatalog.ItemRef> items = catalog.items(List.of(batch.get().itemId()));
      return shelf(Set.of(batch.get().itemId()), items).stream()
          .findFirst()
          .map(i -> new PharmacyViews.Scan(i, batch.get().batchId()));
    }
    return catalog.searchItems(c, 5).stream()
        .filter(i -> c.equalsIgnoreCase(i.code()) || c.equalsIgnoreCase(i.name()))
        .findFirst()
        .flatMap(i -> shelf(Set.of(i.id()), List.of(i)).stream().findFirst())
        .map(i -> new PharmacyViews.Scan(i, null));
  }

  private List<PharmacyViews.ShelfItem> shelf(Set<Long> ids, List<StockCatalog.ItemRef> items) {
    LocalDate today = businessDate.today();
    Map<Long, List<StockLedger.Balance>> byItem =
        ledger.balancesAt(pharmacy()).stream()
            .filter(b -> ids.contains(b.itemId()))
            .filter(b -> sellable(b, today))
            .collect(Collectors.groupingBy(StockLedger.Balance::itemId));
    return items.stream()
        .filter(StockCatalog.ItemRef::active)
        .map(
            i -> {
              List<StockLedger.Balance> bs =
                  byItem.getOrDefault(i.id(), List.of()).stream().sorted(fefo()).toList();
              return new PharmacyViews.ShelfItem(
                  i.id(),
                  i.code(),
                  i.name(),
                  i.unit(),
                  i.gstPct(),
                  bs.stream()
                      .map(StockLedger.Balance::qty)
                      .reduce(BigDecimal.ZERO, BigDecimal::add),
                  bs.stream()
                      .map(
                          b ->
                              new PharmacyViews.ShelfBatch(
                                  b.batchId(),
                                  b.batchNo(),
                                  b.expiryDate(),
                                  b.mrp(),
                                  b.qty(),
                                  b.expiryDate() != null
                                      && !b.expiryDate().isAfter(today.plusDays(EXPIRING_DAYS))))
                      .toList());
            })
        .toList();
  }

  static boolean sellable(StockLedger.Balance b, LocalDate today) {
    return b.qty().signum() > 0
        && !b.quarantined()
        && (b.expiryDate() == null || b.expiryDate().isAfter(today));
  }

  private static Comparator<StockLedger.Balance> fefo() {
    return Comparator.comparing(
            StockLedger.Balance::expiryDate, Comparator.nullsLast(Comparator.naturalOrder()))
        .thenComparing(StockLedger.Balance::batchId);
  }

  // ---- Prescriptions --------------------------------------------------------------------------

  @Transactional(readOnly = true)
  public List<PharmacyViews.Prescription> prescriptions(long patientId) {
    long place = pharmacy();
    List<OrderService.OrderView> open = orders.findOpen(ItemKind.DRUG, patientId);
    Set<Long> itemIds = new HashSet<>();
    open.forEach(
        o ->
            o.items().stream()
                .map(OrderService.ItemView::itemId)
                .filter(Objects::nonNull)
                .forEach(itemIds::add));
    Map<Long, StockCatalog.ItemRef> items =
        catalog.items(itemIds).stream()
            .collect(Collectors.toMap(StockCatalog.ItemRef::id, Function.identity()));
    Map<Long, String> doctorNames =
        doctors.doctors().stream()
            .collect(Collectors.toMap(DoctorCatalog.DoctorRef::id, DoctorCatalog.DoctorRef::name));
    List<PharmacyViews.Prescription> out = new ArrayList<>();
    for (OrderService.OrderView o : open) {
      List<PharmacyViews.RxItem> lines =
          o.items().stream()
              .filter(i -> i.kind() == ItemKind.DRUG && i.status() == ItemStatus.REQUESTED)
              .map(
                  i ->
                      new PharmacyViews.RxItem(
                          i.id(),
                          i.itemId(),
                          items.containsKey(i.itemId()) ? items.get(i.itemId()).name() : "",
                          i.qty(),
                          i.dosage(),
                          ledger.available(i.itemId(), place)))
              .toList();
      if (!lines.isEmpty()) {
        out.add(
            new PharmacyViews.Prescription(
                o.id(),
                o.orderNo(),
                o.orderedAt(),
                o.doctorId(),
                o.doctorId() == null ? null : doctorNames.get(o.doctorId()),
                lines));
      }
    }
    return out;
  }

  // ---- Sale -----------------------------------------------------------------------------------

  @Transactional
  public PharmacyViews.Sale create(NewSale in) {
    shifts.requireOpenShift();
    PatientRef patient =
        in.patientId() == null
            ? null
            : patients
                .byId(in.patientId())
                .orElseThrow(() -> new BusinessRuleException(PharmacyError.UNKNOWN_PATIENT));
    String phone = tidy(in.customerPhone(), 10);
    if (patient == null && phone != null && !PHONE.matcher(phone).matches()) {
      throw new BusinessRuleException(PharmacyError.WALK_IN_PHONE);
    }
    if (in.lines() == null || in.lines().isEmpty()) {
      throw new BusinessRuleException(PharmacyError.NO_LINES);
    }
    if (in.lines().size() > 100) {
      throw new BusinessRuleException(PharmacyError.TOO_MANY_LINES);
    }
    long place = pharmacy();
    LocalDate today = businessDate.today();
    Rx rx = prescriptionItems(patient, in.lines());
    Map<Long, List<StockLedger.Balance>> shelf =
        ledger.balancesAt(place).stream()
            .filter(b -> sellable(b, today))
            .sorted(fefo())
            .collect(
                Collectors.groupingBy(
                    StockLedger.Balance::itemId, LinkedHashMap::new, Collectors.toList()));
    Map<Long, StockCatalog.ItemRef> items =
        catalog.items(shelf.keySet()).stream()
            .collect(Collectors.toMap(StockCatalog.ItemRef::id, Function.identity()));
    Map<Long, BigDecimal> taken = new HashMap<>();
    List<SaleStore.Line> lines = new ArrayList<>();
    int lineNo = 0;
    int inputNo = 0;
    for (NewLine l : in.lines()) {
      inputNo++;
      if (!PharmacyRules.wholeUnits(l.qty())) {
        throw new BusinessRuleException(
            PharmacyError.LINE, inputNo, "quantity must be a whole number above 0");
      }
      BigDecimal left = l.qty();
      for (StockLedger.Balance b : picks(inputNo, l, shelf, taken)) {
        if (left.signum() == 0) {
          break;
        }
        BigDecimal free = b.qty().subtract(taken.getOrDefault(b.batchId(), BigDecimal.ZERO));
        BigDecimal q = left.min(free);
        if (q.signum() <= 0) {
          continue;
        }
        taken.merge(b.batchId(), q, BigDecimal::add);
        left = left.subtract(q);
        StockCatalog.ItemRef item = items.get(b.itemId());
        BigDecimal gstPct = item == null ? BigDecimal.ZERO : item.gstPct();
        BigDecimal mrp = b.mrp() == null ? BigDecimal.ZERO : b.mrp();
        PharmacyRules.LineMoney m = PharmacyRules.line(q, mrp, gstPct);
        lines.add(
            new SaleStore.Line(
                0,
                ++lineNo,
                b.itemId(),
                b.batchId(),
                item == null ? "" : item.name(),
                b.batchNo(),
                b.expiryDate(),
                q,
                mrp,
                gstPct,
                m.amount(),
                m.taxable(),
                m.gst(),
                b.purchaseRate(),
                BigDecimal.ZERO,
                l.orderItemId()));
      }
      if (left.signum() > 0) {
        throw new BusinessRuleException(
            PharmacyError.NOT_ENOUGH, inputNo, l.qty().subtract(left).toPlainString());
      }
    }
    PharmacyRules.Totals t =
        PharmacyRules.totals(lines.stream().map(SaleStore.Line::amount).toList());
    BigDecimal paying = total(in.payment());
    if (paying.compareTo(t.total()) > 0) {
      throw new BusinessRuleException(PharmacyError.TOO_MUCH, t.total().toPlainString());
    }
    if (patient == null && paying.compareTo(t.total()) < 0) {
      throw new BusinessRuleException(PharmacyError.WALK_IN_PAYS, t.total().toPlainString());
    }
    Long doctorId =
        in.doctorId() != null && doctors.doctor(in.doctorId()).isPresent()
            ? in.doctorId()
            : rx.doctorId();
    String billNo = numbers.next(NumberKey.PHARMACY_BILL, today);
    long id =
        store.insert(
            new SaleStore.NewSale(
                billNo,
                rx.items().isEmpty() ? "COUNTER" : "PRESCRIPTION",
                patient == null ? null : patient.id(),
                patient == null ? tidy(in.customerName(), 100) : patient.fullName(),
                patient == null ? phone : patient.mobile(),
                doctorId,
                doctorId == null ? tidy(in.outsideDoctor(), 100) : null,
                rx.orderId(),
                t.gross(),
                t.roundOff(),
                t.total(),
                LocalDateTime.now(clock),
                currentUser.id(),
                today),
            lines);
    for (SaleStore.Line l : lines) {
      ledger.move(
          new StockLedger.Move(
              l.itemId(),
              l.batchId(),
              place,
              MovementType.SALE,
              null,
              l.qty(),
              REF_TYPE,
              id,
              billNo));
    }
    for (Long orderItemId : rx.items()) {
      orders.markItemStatus(orderItemId, ItemStatus.BILLED);
      orders.markItemStatus(orderItemId, ItemStatus.PAID);
      orders.markItemStatus(orderItemId, ItemStatus.COMPLETED);
    }
    audit.record(
        "PHARMACY_SALE",
        "PHARMACY_SALE",
        Long.toString(id),
        Map.of(
            "billNo",
            billNo,
            "lines",
            lines.size(),
            "total",
            t.total().toPlainString(),
            "channel",
            rx.items().isEmpty() ? "COUNTER" : "PRESCRIPTION"));
    SaleStore.Sale saved = store.lock(id).orElseThrow();
    if (paying.signum() > 0) {
      collectInto(saved, in.payment());
    } else if (t.total().signum() == 0) {
      store.pay(saved, BigDecimal.ZERO.setScale(2), "PAID", null);
    }
    lowStock(place, lines.stream().map(SaleStore.Line::itemId).distinct().toList(), items);
    log.info("Pharmacy sale saleId={} lines={}", id, lines.size());
    return view(id);
  }

  /** Batches to take for one line: the one asked for, or every sellable one first expiry first. */
  private List<StockLedger.Balance> picks(
      int no, NewLine l, Map<Long, List<StockLedger.Balance>> shelf, Map<Long, BigDecimal> taken) {
    if (l.batchId() == null) {
      if (l.itemId() == null) {
        throw new BusinessRuleException(PharmacyError.LINE, no, "choose a medicine");
      }
      List<StockLedger.Balance> list = shelf.getOrDefault(l.itemId(), List.of());
      if (list.isEmpty()) {
        throw new BusinessRuleException(PharmacyError.NOT_ENOUGH, no, "0");
      }
      return list;
    }
    StockLedger.Balance chosen =
        shelf.values().stream()
            .flatMap(List::stream)
            .filter(b -> b.batchId() == l.batchId())
            .findFirst()
            .orElseThrow(
                () ->
                    new BusinessRuleException(
                        PharmacyError.LINE,
                        no,
                        "this batch is expired, held back or not on the pharmacy shelf"));
    if (l.itemId() != null && l.itemId() != chosen.itemId()) {
      throw new BusinessRuleException(
          PharmacyError.LINE, no, "the batch belongs to another medicine");
    }
    StockLedger.Balance first =
        shelf.get(chosen.itemId()).stream()
            .filter(b -> b.qty().compareTo(taken.getOrDefault(b.batchId(), BigDecimal.ZERO)) > 0)
            .findFirst()
            .orElse(chosen);
    if (first.batchId() != chosen.batchId()
        && !Objects.equals(first.expiryDate(), chosen.expiryDate())
        && !currentUser.has(BATCH_OVERRIDE)) {
      throw new PermissionDeniedException(PharmacyError.NON_FEFO, no);
    }
    return List.of(chosen);
  }

  private record Rx(List<Long> items, Long orderId, Long doctorId) {}

  /** The prescription lines being dispensed: open, for this patient, matching the medicine. */
  private Rx prescriptionItems(PatientRef patient, List<NewLine> lines) {
    List<Long> wanted = lines.stream().map(NewLine::orderItemId).filter(Objects::nonNull).toList();
    if (wanted.isEmpty()) {
      return new Rx(List.of(), null, null);
    }
    if (patient == null) {
      throw new ConflictException(PharmacyError.PRESCRIPTION);
    }
    Map<Long, OrderService.ItemView> open = new HashMap<>();
    Map<Long, OrderService.OrderView> orderOf = new HashMap<>();
    for (OrderService.OrderView o : orders.findOpen(ItemKind.DRUG, patient.id())) {
      o.items().stream()
          .filter(i -> i.kind() == ItemKind.DRUG && i.status() == ItemStatus.REQUESTED)
          .forEach(
              i -> {
                open.put(i.id(), i);
                orderOf.put(i.id(), o);
              });
    }
    Set<Long> seen = new HashSet<>();
    for (NewLine l : lines) {
      if (l.orderItemId() == null) {
        continue;
      }
      OrderService.ItemView item = open.get(l.orderItemId());
      if (item == null
          || !seen.add(l.orderItemId())
          || (l.itemId() != null && !l.itemId().equals(item.itemId()))) {
        throw new ConflictException(PharmacyError.PRESCRIPTION);
      }
    }
    OrderService.OrderView first = orderOf.get(wanted.getFirst());
    return new Rx(List.copyOf(seen), first.id(), first.doctorId());
  }

  @Transactional
  public PharmacyViews.Sale collect(long saleId, List<Part> parts) {
    shifts.requireOpenShift();
    collectInto(store.lock(saleId).orElseThrow(NotFoundException::new), parts);
    return view(saleId);
  }

  private void collectInto(SaleStore.Sale s, List<Part> parts) {
    if (!Set.of("UNPAID", "PARTIALLY_PAID").contains(s.status())) {
      throw new ConflictException(PharmacyError.STATE, label(s.status()));
    }
    BigDecimal due = s.total().subtract(s.paid());
    BigDecimal amount = total(parts);
    if (amount.compareTo(due) > 0) {
      throw new BusinessRuleException(PharmacyError.TOO_MUCH, due.toPlainString());
    }
    PaymentService.Receipt receipt =
        payments.collect(
            new PaymentService.Purpose(
                PaymentKind.PAYMENT,
                PaymentSource.PHARMACY,
                s.patientId(),
                null,
                null,
                REF_TYPE,
                s.id()),
            parts);
    BigDecimal paid = s.paid().add(amount);
    if (!store.pay(
        s, paid, PharmacyRules.statusAfterPayment(paid, s.total()), receipt.receiptNo())) {
      throw new ConflictException(PharmacyError.CHANGED);
    }
    audit.record(
        "PHARMACY_PAID",
        "PHARMACY_SALE",
        Long.toString(s.id()),
        Map.of(
            "billNo", s.billNo(),
            "receiptNo", receipt.receiptNo(),
            "amount", amount.toPlainString()));
  }

  private void lowStock(long place, List<Long> itemIds, Map<Long, StockCatalog.ItemRef> items) {
    for (Long id : itemIds) {
      StockCatalog.ItemRef item = items.get(id);
      if (item == null || item.reorderLevel() == null || item.reorderLevel().signum() <= 0) {
        continue;
      }
      BigDecimal left = ledger.available(id, place);
      if (left.compareTo(item.reorderLevel()) <= 0) {
        notifications.send(
            Notice.toRoles(
                    "PHARMACY_LOW_STOCK",
                    left.signum() == 0 ? Notice.Severity.CRITICAL : Notice.Severity.WARNING,
                    (left.signum() == 0 ? "Out of stock: " : "Low stock: ") + item.name(),
                    left.toPlainString() + " left on the pharmacy shelf. Ask the store for more.",
                    Set.of("PHARMACY_STAFF", "STORE_INCHARGE"))
                .about("ITEM", Long.toString(id))
                .by(currentUser.id()));
      }
    }
  }

  // ---- Reading --------------------------------------------------------------------------------

  @Transactional(readOnly = true)
  public PharmacyViews.Sale view(long id) {
    SaleStore.Sale s = store.find(id).orElseThrow(NotFoundException::new);
    List<SaleStore.Line> lines = store.lines(id);
    String uhid =
        s.patientId() == null
            ? null
            : patients.byId(s.patientId()).map(PatientRef::uhid).orElse(null);
    String doctor =
        s.doctorId() == null
            ? s.outsideDoctor()
            : doctors.doctor(s.doctorId()).map(DoctorCatalog.DoctorRef::name).orElse(null);
    return new PharmacyViews.Sale(
        s.id(),
        s.billNo(),
        s.channel(),
        s.patientId(),
        uhid,
        s.customerName(),
        s.customerPhone(),
        doctor,
        s.receiptNo(),
        s.gross(),
        s.roundOff(),
        s.total(),
        lines.stream().map(SaleStore.Line::taxable).reduce(BigDecimal.ZERO, BigDecimal::add),
        lines.stream().map(SaleStore.Line::gst).reduce(BigDecimal.ZERO, BigDecimal::add),
        s.paid(),
        s.refunded(),
        s.refundDue(),
        Set.of("UNPAID", "PARTIALLY_PAID").contains(s.status())
            ? s.total().subtract(s.paid())
            : BigDecimal.ZERO.setScale(2),
        s.status(),
        s.cancelReason(),
        s.createdAt(),
        userNames.of(List.of(s.createdBy())).get(s.createdBy()),
        s.businessDate(),
        s.version(),
        lines.stream()
            .map(
                l ->
                    new PharmacyViews.Line(
                        l.id(),
                        l.lineNo(),
                        l.itemId(),
                        l.itemName(),
                        l.batchNo(),
                        l.expiryDate(),
                        l.qty(),
                        l.mrp(),
                        l.gstPct(),
                        l.amount(),
                        l.taxable(),
                        l.gst(),
                        l.returnedQty()))
            .toList(),
        store.returnsOf(id).stream()
            .map(
                r ->
                    new PharmacyViews.ReturnView(
                        r.id(),
                        r.returnNo(),
                        r.status(),
                        r.reason(),
                        r.amount(),
                        r.decisionNote(),
                        r.createdAt()))
            .toList());
  }

  @Transactional(readOnly = true)
  public PharmacyViews.Sale viewByNo(String billNo) {
    return view(store.findByNo(billNo).orElseThrow(NotFoundException::new).id());
  }

  @Transactional(readOnly = true)
  public PharmacyViews.Page register(SaleStore.Filter f, int page, int size) {
    return new PharmacyViews.Page(
        store.register(f, page, size).stream().map(Sales::row).toList(),
        store.count(f),
        page,
        size);
  }

  @Transactional(readOnly = true)
  public List<PharmacyViews.Row> refundsDue() {
    return store.refundsDue().stream().map(Sales::row).toList();
  }

  @Transactional(readOnly = true)
  public PharmacyViews.Receipt receiptProfile() {
    return new PharmacyViews.Receipt(
        settings.text("pharmacy.gstin").orElse(null),
        settings.text("pharmacy.drugLicence").orElse(null),
        settings.text("pharmacy.receiptNote").orElse(null));
  }

  static PharmacyViews.Row row(SaleStore.Sale s) {
    return new PharmacyViews.Row(
        s.id(),
        s.billNo(),
        s.channel(),
        s.customerName() == null ? "Walk-in" : s.customerName(),
        s.total(),
        s.paid(),
        s.refunded(),
        s.status(),
        s.createdAt());
  }

  static BigDecimal total(List<Part> parts) {
    if (parts == null) {
      return BigDecimal.ZERO;
    }
    return parts.stream()
        .map(Part::amount)
        .filter(Objects::nonNull)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  static String label(String status) {
    return switch (status) {
      case "UNPAID" -> "unpaid";
      case "PARTIALLY_PAID" -> "part paid";
      case "PAID" -> "paid";
      case "CANCEL_PENDING" -> "waiting for cancellation approval";
      case "REFUND_DUE" -> "waiting for a refund";
      case "CANCELLED" -> "cancelled";
      default -> status.toLowerCase(java.util.Locale.ROOT);
    };
  }

  static String tidy(String s, int max) {
    if (s == null || s.isBlank()) {
      return null;
    }
    String t = s.strip();
    return t.length() > max ? t.substring(0, max) : t;
  }
}
