package com.nallam.hms.store.application;

import com.nallam.hms.common.approvals.api.ApprovalDecided;
import com.nallam.hms.common.approvals.api.ApprovalService;
import com.nallam.hms.common.approvals.api.ApprovalType;
import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.masters.api.StockCatalog;
import com.nallam.hms.masters.api.StockCatalog.ItemRef;
import com.nallam.hms.masters.api.StockCatalog.SupplierRef;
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
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.platform.api.settings.SettingsReader;
import com.nallam.hms.store.domain.GrnRules;
import com.nallam.hms.store.domain.StoreError;
import com.nallam.hms.store.infrastructure.GrnStore;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Receive Stock (K09 §3): a supplier's bill is checked, then posted to the Central Store at once,
 * or sent to the owner when it has exceptions. Posting writes each batch and its movement in the
 * same transaction as the bill.
 */
@Service
public class Receiving {

  static final String REF_TYPE = "GRN";
  private static final Logger log = LoggerFactory.getLogger(Receiving.class);

  public record NewLine(
      long itemId,
      String batchNo,
      LocalDate mfgDate,
      LocalDate expiryDate,
      BigDecimal invoiceQty,
      BigDecimal receivedQty,
      BigDecimal rate,
      BigDecimal mrp) {}

  public record NewGrn(
      long supplierId,
      String invoiceNo,
      LocalDate invoiceDate,
      String docsNote,
      BigDecimal billTotal,
      List<NewLine> lines) {}

  private static final String WAITING = "GRN_WAITING";

  private final GrnStore store;
  private final StockLedger ledger;
  private final StockCatalog catalog;
  private final ApprovalService approvals;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final SettingsReader settings;
  private final AuditTrail audit;
  private final NotificationService notifications;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final Clock clock;

  Receiving(
      GrnStore store,
      StockLedger ledger,
      StockCatalog catalog,
      ApprovalService approvals,
      NumberService numbers,
      BusinessDateService businessDate,
      SettingsReader settings,
      AuditTrail audit,
      NotificationService notifications,
      CurrentUser currentUser,
      UserNames userNames,
      Clock clock) {
    this.store = store;
    this.ledger = ledger;
    this.catalog = catalog;
    this.approvals = approvals;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.settings = settings;
    this.audit = audit;
    this.notifications = notifications;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.clock = clock;
  }

  /** Asked while the bill is typed, so nobody finds out after entering every line. */
  @Transactional(readOnly = true)
  public StoreViews.InvoiceCheck checkInvoice(long supplierId, String invoiceNo) {
    String no = tidy(invoiceNo, 40);
    return new StoreViews.InvoiceCheck(no != null && store.received(supplierId, no));
  }

  @Transactional
  public StoreViews.Grn receive(NewGrn in) {
    SupplierRef supplier =
        catalog
            .supplier(in.supplierId())
            .orElseThrow(() -> new BusinessRuleException(StoreError.SUPPLIER));
    String invoiceNo = tidy(in.invoiceNo(), 40);
    LocalDate today = businessDate.today();
    if (invoiceNo == null || in.invoiceDate() == null || in.invoiceDate().isAfter(today)) {
      throw new BusinessRuleException(StoreError.INVOICE);
    }
    String docs = tidy(in.docsNote(), 200);
    if (docs == null) {
      throw new BusinessRuleException(StoreError.DOCS);
    }
    GrnRules.checkCount(in.lines() == null ? 0 : in.lines().size());
    Map<Long, ItemRef> items =
        catalog.items(in.lines().stream().map(NewLine::itemId).collect(Collectors.toSet())).stream()
            .collect(Collectors.toMap(ItemRef::id, Function.identity()));
    String grnNo = numbers.next(NumberKey.GRN, today);
    List<GrnRules.Line> checked = new ArrayList<>();
    List<GrnStore.Line> rows = new ArrayList<>();
    BigDecimal subtotal = BigDecimal.ZERO;
    BigDecimal tax = BigDecimal.ZERO;
    BigDecimal billed = BigDecimal.ZERO;
    int no = 1;
    for (NewLine l : in.lines()) {
      ItemRef item = items.get(l.itemId());
      if (item == null || !item.active() || "LAB".equals(item.type())) {
        throw new BusinessRuleException(
            StoreError.LINE, no, "choose an active medicine, consumable or general item");
      }
      GrnRules.Line r =
          new GrnRules.Line(
              no,
              item.type(),
              l.batchNo(),
              l.mfgDate(),
              l.expiryDate(),
              l.invoiceQty(),
              l.receivedQty(),
              l.rate(),
              l.mrp());
      GrnRules.check(r, today);
      checked.add(r);
      BigDecimal amount = GrnRules.amount(l.receivedQty(), l.rate());
      subtotal = subtotal.add(amount);
      tax = tax.add(GrnRules.tax(amount, item.gstPct()));
      // The supplier's printed total counts what was billed, not what arrived.
      BigDecimal onBill = GrnRules.amount(l.invoiceQty(), l.rate());
      billed = billed.add(onBill).add(GrnRules.tax(onBill, item.gstPct()));
      rows.add(
          new GrnStore.Line(
              no,
              item.id(),
              GrnRules.batchNo(l.batchNo(), item.type(), grnNo),
              l.mfgDate(),
              l.expiryDate(),
              l.invoiceQty(),
              l.receivedQty(),
              l.rate(),
              l.mrp() != null ? l.mrp() : "CONSUMABLE".equals(item.type()) ? l.rate() : null,
              item.gstPct(),
              amount,
              null));
      no++;
    }
    BigDecimal total = subtotal.add(tax);
    List<String> exceptions =
        GrnRules.exceptions(supplier.active(), checked, total, today, limits());
    long place = central();
    LocalDateTime now = LocalDateTime.now(clock);
    long id =
        store
            .insert(
                new GrnStore.Header(
                    0,
                    grnNo,
                    supplier.id(),
                    invoiceNo,
                    in.invoiceDate(),
                    place,
                    docs,
                    subtotal,
                    tax,
                    total,
                    in.billTotal(),
                    in.billTotal() == null ? null : in.billTotal().subtract(billed),
                    exceptions.isEmpty() ? null : String.join("; ", exceptions),
                    exceptions.isEmpty() ? "POSTED" : "PENDING_APPROVAL",
                    null,
                    now,
                    currentUser.id(),
                    exceptions.isEmpty() ? now : null,
                    0),
                today,
                rows)
            .orElseThrow(() -> new ConflictException(StoreError.DUPLICATE_INVOICE, invoiceNo));
    audit.record(
        "GRN_RECEIVED",
        "GRN",
        Long.toString(id),
        Map.of(
            "grnNo",
            grnNo,
            "lines",
            rows.size(),
            "total",
            total.toPlainString(),
            "billTotal",
            in.billTotal() == null ? "" : in.billTotal().toPlainString(),
            "exceptions",
            exceptions.size()));
    if (exceptions.isEmpty()) {
      post(store.lock(id).orElseThrow(), true);
    } else {
      ApprovalService.Requested r =
          approvals.request(
              new ApprovalService.NewRequest(
                  ApprovalType.GRN_EXCEPTION,
                  REF_TYPE,
                  id,
                  grnNo,
                  null,
                  total,
                  null,
                  String.join("; ", exceptions),
                  Map.of(
                      "Supplier",
                      supplier.name(),
                      "Invoice",
                      invoiceNo,
                      "Lines",
                      Integer.toString(rows.size()))));
      store.setApproval(id, r.requestId());
      if (!r.approvedAtOnce()) {
        notifications.send(
            new Notice(
                WAITING,
                Notice.Severity.WARNING,
                "Supplier bill needs your approval",
                grnNo
                    + " (Rs "
                    + total.toPlainString()
                    + ") is not in stock until you decide it in Approvals.",
                Set.of("SUPER_ADMIN"),
                null,
                "GRN",
                Long.toString(id),
                currentUser.id()));
      }
    }
    log.info("GRN received grnId={} lines={} exceptions={}", id, rows.size(), exceptions.size());
    return view(id);
  }

  /** The owner's answer on a bill with exceptions; runs in the decision's own transaction. */
  @EventListener
  public void onDecision(ApprovalDecided d) {
    if (d.type() != ApprovalType.GRN_EXCEPTION || !REF_TYPE.equals(d.refType())) {
      return;
    }
    GrnStore.Header h = store.lock(d.refId()).orElse(null);
    if (h == null || !"PENDING_APPROVAL".equals(h.status())) {
      return;
    }
    notifications.close(WAITING, Long.toString(h.id()));
    if (d.approved()) {
      post(h, false);
    } else {
      if (!store.markRejected(h)) {
        throw new ConflictException(
            StoreError.NOT_PENDING, h.status().toLowerCase(java.util.Locale.ROOT));
      }
      audit.record("GRN_REJECTED", "GRN", Long.toString(h.id()), Map.of("grnNo", h.grnNo()));
    }
  }

  private void post(GrnStore.Header h, boolean statusAlreadyPosted) {
    for (GrnStore.Line l : store.lines(h.id())) {
      long batch =
          ledger.findOrCreateBatch(l.itemId(), l.batchNo(), l.expiryDate(), l.mrp(), l.rate());
      store.setLineBatch(h.id(), l.lineNo(), batch);
      ledger.move(
          new StockLedger.Move(
              l.itemId(),
              batch,
              h.locationId(),
              MovementType.GRN,
              l.receivedQty(),
              null,
              REF_TYPE,
              h.id(),
              h.grnNo()));
    }
    if (!statusAlreadyPosted && !store.markPosted(h, LocalDateTime.now(clock))) {
      throw new ConflictException(
          StoreError.NOT_PENDING, h.status().toLowerCase(java.util.Locale.ROOT));
    }
    audit.record(
        "GRN_POSTED",
        "GRN",
        Long.toString(h.id()),
        Map.of("grnNo", h.grnNo(), "total", h.total().toPlainString()));
    notifications.send(
        new Notice(
            "GRN_POSTED",
            Notice.Severity.INFO,
            "Stock received",
            h.grnNo() + " posted to the Central Store (Rs " + h.total().toPlainString() + ").",
            Set.of("SUPER_ADMIN"),
            null,
            "GRN",
            Long.toString(h.id()),
            currentUser.id()));
  }

  @Transactional(readOnly = true)
  public StoreViews.Grn view(long id) {
    GrnStore.Header h = store.find(id).orElseThrow(NotFoundException::new);
    List<GrnStore.Line> lines = store.lines(id);
    Map<Long, ItemRef> items =
        catalog
            .items(lines.stream().map(GrnStore.Line::itemId).collect(Collectors.toSet()))
            .stream()
            .collect(Collectors.toMap(ItemRef::id, Function.identity()));
    String supplier = catalog.supplier(h.supplierId()).map(SupplierRef::name).orElse("");
    return new StoreViews.Grn(
        h.id(),
        h.grnNo(),
        supplier,
        h.invoiceNo(),
        h.invoiceDate(),
        h.docsNote(),
        h.subtotal(),
        h.tax(),
        h.total(),
        h.billTotal(),
        h.billDiff(),
        h.exceptions(),
        h.status(),
        h.createdAt(),
        userNames.of(List.of(h.createdBy())).getOrDefault(h.createdBy(), ""),
        h.postedAt(),
        lines.stream()
            .map(
                l -> {
                  ItemRef i = items.get(l.itemId());
                  return new StoreViews.GrnLine(
                      l.lineNo(),
                      l.itemId(),
                      i == null ? "" : i.name(),
                      i == null ? "" : i.unit(),
                      l.batchNo(),
                      l.mfgDate(),
                      l.expiryDate(),
                      l.invoiceQty(),
                      l.receivedQty(),
                      l.rate(),
                      l.mrp(),
                      l.gstPct(),
                      GrnRules.tax(l.amount(), l.gstPct()),
                      l.amount());
                })
            .toList());
  }

  @Transactional(readOnly = true)
  public List<StoreViews.GrnRow> list(LocalDate from, LocalDate to, String status) {
    List<GrnStore.Header> rows = store.list(from, to, status);
    Map<Long, String> suppliers =
        catalog.suppliers().stream().collect(Collectors.toMap(SupplierRef::id, SupplierRef::name));
    Map<Long, String> names =
        rows.isEmpty()
            ? Map.of()
            : userNames.of(rows.stream().map(GrnStore.Header::createdBy).distinct().toList());
    return rows.stream()
        .map(
            h ->
                new StoreViews.GrnRow(
                    h.id(),
                    h.grnNo(),
                    suppliers.getOrDefault(h.supplierId(), ""),
                    h.invoiceNo(),
                    h.invoiceDate(),
                    h.total(),
                    h.billDiff(),
                    h.status(),
                    h.exceptions(),
                    h.createdAt(),
                    names.getOrDefault(h.createdBy(), "")))
        .toList();
  }

  /** For the price change alert and the bill total on Receive Stock, before anything is posted. */
  @Transactional(readOnly = true)
  public List<StoreViews.Price> prices(Set<Long> itemIds) {
    Map<Long, GrnStore.LastPrice> last =
        store.lastPrices(itemIds).stream()
            .collect(Collectors.toMap(GrnStore.LastPrice::itemId, Function.identity()));
    Map<Long, String> suppliers =
        catalog.suppliers().stream().collect(Collectors.toMap(SupplierRef::id, SupplierRef::name));
    return catalog.items(itemIds).stream()
        .map(
            i -> {
              GrnStore.LastPrice p = last.get(i.id());
              return new StoreViews.Price(
                  i.id(),
                  i.gstPct(),
                  p == null ? null : p.rate(),
                  p == null ? null : p.invoiceDate(),
                  p == null ? null : suppliers.get(p.supplierId()));
            })
        .toList();
  }

  private long central() {
    return catalog.place(StockCatalog.CENTRAL_STORE).orElseThrow().id();
  }

  private GrnRules.Limits limits() {
    return new GrnRules.Limits(
        settings.amount("store.shortDatedDays").orElse(BigDecimal.valueOf(30)).intValue(),
        settings.amount("store.discrepancyPct").orElse(BigDecimal.TEN),
        settings.amount("store.highValueBill").orElse(new BigDecimal("250000")));
  }

  static String tidy(String text, int max) {
    if (text == null || text.isBlank()) {
      return null;
    }
    String t = text.strip().replaceAll("\\s+", " ");
    return t.length() > max ? t.substring(0, max) : t;
  }
}
