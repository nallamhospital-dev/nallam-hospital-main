package com.nallam.hms.pharmacy.application;

import com.nallam.hms.common.approvals.api.ApprovalDecided;
import com.nallam.hms.common.approvals.api.ApprovalService;
import com.nallam.hms.common.approvals.api.ApprovalType;
import com.nallam.hms.common.payments.api.PaymentKind;
import com.nallam.hms.common.payments.api.PaymentService;
import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.common.payments.api.PaymentSource;
import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.pharmacy.domain.PharmacyError;
import com.nallam.hms.pharmacy.domain.PharmacyRules;
import com.nallam.hms.pharmacy.infrastructure.SaleStore;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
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
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Returns and cancellations (K10 §6–§7): the pharmacy asks, the Admin or Owner decides. On a yes
 * the stock goes back to its own batch (restock or cancellation) and the refund falls due; the
 * pharmacy then pays it out from its open shift.
 */
@Service
public class Refunds {

  public record ReturnLineInput(long saleLineId, BigDecimal qty, String disposition) {}

  static final String RETURN_REF = "PHARMACY_RETURN";
  static final Set<String> DISPOSITIONS = Set.of("RESTOCK", "QUARANTINE", "WRITE_OFF");

  private final SaleStore store;
  private final Sales sales;
  private final StockLedger ledger;
  private final ApprovalService approvals;
  private final PaymentService payments;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  Refunds(
      SaleStore store,
      Sales sales,
      StockLedger ledger,
      ApprovalService approvals,
      PaymentService payments,
      NumberService numbers,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.sales = sales;
    this.ledger = ledger;
    this.approvals = approvals;
    this.payments = payments;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Transactional
  public PharmacyViews.Sale requestReturn(
      long saleId, String reasonText, List<ReturnLineInput> input) {
    String reason = Sales.tidy(reasonText, 200);
    if (reason == null) {
      throw new BusinessRuleException(PharmacyError.REASON);
    }
    SaleStore.Sale s = store.lock(saleId).orElseThrow(NotFoundException::new);
    if (!"PAID".equals(s.status())) {
      throw new ConflictException(PharmacyError.STATE, Sales.label(s.status()));
    }
    if (input == null || input.isEmpty()) {
      throw new BusinessRuleException(PharmacyError.RETURN_LINE, 1, "choose what comes back");
    }
    Map<Long, SaleStore.Line> lines =
        store.lines(saleId).stream()
            .collect(Collectors.toMap(SaleStore.Line::id, Function.identity()));
    Map<Long, BigDecimal> pending = store.pendingReturnQty(saleId);
    LocalDate today = businessDate.today();
    List<SaleStore.ReturnLine> out = new ArrayList<>();
    BigDecimal amount = BigDecimal.ZERO;
    int no = 0;
    for (ReturnLineInput r : input) {
      no++;
      SaleStore.Line l = lines.get(r.saleLineId());
      if (l == null) {
        throw new BusinessRuleException(PharmacyError.RETURN_LINE, no, "not on this bill");
      }
      if (!PharmacyRules.wholeUnits(r.qty())) {
        throw new BusinessRuleException(
            PharmacyError.RETURN_LINE, no, "quantity must be a whole number above 0");
      }
      BigDecimal left =
          l.qty().subtract(l.returnedQty()).subtract(pending.getOrDefault(l.id(), BigDecimal.ZERO));
      if (r.qty().compareTo(left) > 0) {
        throw new BusinessRuleException(
            PharmacyError.RETURN_LINE, no, "only " + left.toPlainString() + " can come back");
      }
      if (r.disposition() == null || !DISPOSITIONS.contains(r.disposition())) {
        throw new BusinessRuleException(
            PharmacyError.RETURN_LINE, no, "choose restock, quarantine or write off");
      }
      if ("RESTOCK".equals(r.disposition())
          && l.expiryDate() != null
          && !l.expiryDate().isAfter(today)) {
        throw new BusinessRuleException(
            PharmacyError.RETURN_LINE, no, "an expired batch cannot go back on the shelf");
      }
      BigDecimal refund = PharmacyRules.refund(l.amount(), l.qty(), r.qty());
      amount = amount.add(refund);
      out.add(new SaleStore.ReturnLine(l.id(), r.qty(), r.disposition(), refund));
    }
    String returnNo = numbers.next(NumberKey.PHARMACY_RETURN, today);
    long returnId =
        store.insertReturn(
            returnNo, saleId, reason, amount, LocalDateTime.now(clock), currentUser.id(), out);
    audit.record(
        "PHARMACY_RETURN_REQUESTED",
        "PHARMACY_SALE",
        Long.toString(saleId),
        Map.of("returnNo", returnNo, "amount", amount.toPlainString()));
    ApprovalService.Requested req =
        approvals.request(
            new ApprovalService.NewRequest(
                ApprovalType.PHARMACY_RETURN,
                RETURN_REF,
                returnId,
                returnNo + " · " + s.billNo(),
                s.patientId(),
                amount,
                null,
                reason,
                Map.of("billNo", s.billNo(), "returnNo", returnNo, "lines", "" + out.size())));
    store.setReturnApproval(returnId, req.requestId());
    if (req.approvedAtOnce()) {
      applyReturn(returnId, true, null);
    }
    return sales.view(saleId);
  }

  @Transactional
  public PharmacyViews.Sale requestCancel(long saleId, int version, String reasonText) {
    String reason = Sales.tidy(reasonText, 200);
    if (reason == null) {
      throw new BusinessRuleException(PharmacyError.REASON);
    }
    SaleStore.Sale s = store.lock(saleId).orElseThrow(NotFoundException::new);
    if (s.version() != version) {
      throw new ConflictException(PharmacyError.CHANGED);
    }
    if (!Set.of("UNPAID", "PARTIALLY_PAID", "PAID").contains(s.status())) {
      throw new ConflictException(PharmacyError.STATE, Sales.label(s.status()));
    }
    if (!store.returnsOf(saleId).isEmpty()) {
      throw new ConflictException(PharmacyError.CANCEL_BLOCKED, "This bill already has a return.");
    }
    if (!s.businessDate().equals(businessDate.today())) {
      throw new ConflictException(
          PharmacyError.CANCEL_BLOCKED, "Only today's bills can be cancelled.");
    }
    ApprovalService.Requested req =
        approvals.request(
            new ApprovalService.NewRequest(
                ApprovalType.PHARMACY_BILL_CANCEL,
                Sales.REF_TYPE,
                saleId,
                s.billNo(),
                s.patientId(),
                s.total(),
                null,
                reason,
                Map.of("billNo", s.billNo(), "paid", s.paid().toPlainString())));
    if (!store.setState(s, "CANCEL_PENDING", reason, req.requestId(), s.refundDue())) {
      throw new ConflictException(PharmacyError.CHANGED);
    }
    audit.record(
        "PHARMACY_CANCEL_REQUESTED",
        "PHARMACY_SALE",
        Long.toString(saleId),
        Map.of("billNo", s.billNo()));
    if (req.approvedAtOnce()) {
      applyCancel(saleId, true);
    }
    return sales.view(saleId);
  }

  /** Runs inside the decision's transaction, so the decision and its effect land together. */
  @EventListener
  public void onDecision(ApprovalDecided d) {
    if (d.type() == ApprovalType.PHARMACY_RETURN && RETURN_REF.equals(d.refType())) {
      applyReturn(d.refId(), d.approved(), d.note());
    } else if (d.type() == ApprovalType.PHARMACY_BILL_CANCEL
        && Sales.REF_TYPE.equals(d.refType())) {
      applyCancel(d.refId(), d.approved());
    }
  }

  private void applyReturn(long returnId, boolean approved, String note) {
    SaleStore.Return r = store.lockReturn(returnId).orElseThrow(NotFoundException::new);
    if (!"PENDING".equals(r.status())) {
      return;
    }
    LocalDateTime now = LocalDateTime.now(clock);
    store.decideReturn(returnId, approved ? "APPROVED" : "REJECTED", currentUser.id(), now, note);
    if (!approved) {
      audit.record(
          "PHARMACY_RETURN_REJECTED",
          "PHARMACY_SALE",
          Long.toString(r.saleId()),
          Map.of("returnNo", r.returnNo()));
      return;
    }
    SaleStore.Sale s = store.lock(r.saleId()).orElseThrow();
    Map<Long, SaleStore.Line> lines =
        store.lines(s.id()).stream()
            .collect(Collectors.toMap(SaleStore.Line::id, Function.identity()));
    long place = sales.pharmacy();
    for (SaleStore.ReturnLine rl : store.returnLines(returnId)) {
      SaleStore.Line l = lines.get(rl.saleLineId());
      store.addReturned(l.id(), rl.qty());
      if ("RESTOCK".equals(rl.disposition())) {
        ledger.move(
            new StockLedger.Move(
                l.itemId(),
                l.batchId(),
                place,
                MovementType.RETURN,
                rl.qty(),
                null,
                RETURN_REF,
                returnId,
                r.returnNo()));
      }
    }
    BigDecimal due = s.refundDue().add(r.amount());
    if (!store.setState(s, "REFUND_DUE", null, s.approvalId(), due)) {
      throw new ConflictException(PharmacyError.CHANGED);
    }
    audit.record(
        "PHARMACY_RETURN_APPROVED",
        "PHARMACY_SALE",
        Long.toString(s.id()),
        Map.of("returnNo", r.returnNo(), "refundDue", due.toPlainString()));
  }

  private void applyCancel(long saleId, boolean approved) {
    SaleStore.Sale s = store.lock(saleId).orElseThrow(NotFoundException::new);
    if (!"CANCEL_PENDING".equals(s.status())) {
      return;
    }
    if (!approved) {
      String back = PharmacyRules.statusAfterPayment(s.paid(), s.total());
      store.setState(s, back, null, null, s.refundDue());
      audit.record(
          "PHARMACY_CANCEL_REJECTED",
          "PHARMACY_SALE",
          Long.toString(saleId),
          Map.of("billNo", s.billNo()));
      return;
    }
    long place = sales.pharmacy();
    for (SaleStore.Line l : store.lines(saleId)) {
      ledger.move(
          new StockLedger.Move(
              l.itemId(),
              l.batchId(),
              place,
              MovementType.RETURN,
              l.qty(),
              null,
              Sales.REF_TYPE,
              saleId,
              "Cancelled " + s.billNo()));
    }
    BigDecimal due = s.paid().subtract(s.refunded());
    String to = due.signum() > 0 ? "REFUND_DUE" : "CANCELLED";
    if (!store.setState(s, to, s.cancelReason(), s.approvalId(), due)) {
      throw new ConflictException(PharmacyError.CHANGED);
    }
    audit.record(
        "PHARMACY_CANCELLED",
        "PHARMACY_SALE",
        Long.toString(saleId),
        Map.of("billNo", s.billNo(), "refundDue", due.toPlainString()));
  }

  /** Pays the whole refund due in one mode, from the pharmacist's open shift. */
  @Transactional
  public PharmacyViews.Sale payRefund(long saleId, Part part) {
    SaleStore.Sale s = store.lock(saleId).orElseThrow(NotFoundException::new);
    if (!"REFUND_DUE".equals(s.status()) || s.refundDue().signum() <= 0) {
      throw new ConflictException(PharmacyError.NOTHING_DUE);
    }
    Part exact = new Part(part.mode(), s.refundDue(), null, part.reference());
    PaymentService.Receipt receipt =
        payments.refund(
            new PaymentService.Purpose(
                PaymentKind.REFUND,
                PaymentSource.PHARMACY,
                s.patientId(),
                null,
                null,
                Sales.REF_TYPE,
                s.id()),
            exact);
    BigDecimal refunded = s.refunded().add(s.refundDue());
    String to = s.cancelReason() != null ? "CANCELLED" : "PAID";
    if (!store.refunded(s, refunded, BigDecimal.ZERO.setScale(2), to)) {
      throw new ConflictException(PharmacyError.CHANGED);
    }
    audit.record(
        "PHARMACY_REFUND_PAID",
        "PHARMACY_SALE",
        Long.toString(saleId),
        Map.of(
            "billNo", s.billNo(),
            "receiptNo", receipt.receiptNo(),
            "amount", exact.amount().toPlainString()));
    return sales.view(saleId);
  }
}
