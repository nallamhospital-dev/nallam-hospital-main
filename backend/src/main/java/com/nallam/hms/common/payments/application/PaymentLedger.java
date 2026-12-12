package com.nallam.hms.common.payments.application;

import com.nallam.hms.common.payments.api.PaymentKind;
import com.nallam.hms.common.payments.api.PaymentMode;
import com.nallam.hms.common.payments.api.PaymentService;
import com.nallam.hms.common.payments.domain.PaymentError;
import com.nallam.hms.common.payments.domain.PaymentRules;
import com.nallam.hms.common.payments.domain.PaymentRules.CleanPart;
import com.nallam.hms.common.payments.infrastructure.PaymentStore;
import com.nallam.hms.common.shifts.api.Counter;
import com.nallam.hms.common.shifts.api.ShiftService;
import com.nallam.hms.common.shifts.api.ShiftService.OpenShift;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link PaymentService}: numbered receipts stamped with the cashier's open shift. */
@Service
class PaymentLedger implements PaymentService {

  private static final Logger log = LoggerFactory.getLogger(PaymentLedger.class);

  private final PaymentStore store;
  private final ShiftService shifts;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final CurrentUser currentUser;
  private final Clock clock;

  PaymentLedger(
      PaymentStore store,
      ShiftService shifts,
      NumberService numbers,
      BusinessDateService businessDate,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.shifts = shifts;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Receipt collect(Purpose purpose, List<Part> parts) {
    if (purpose.kind() == null || purpose.kind().isOut() || purpose.source() == null) {
      throw new BusinessRuleException(PaymentError.REFUND_KIND);
    }
    List<CleanPart> clean = PaymentRules.clean(parts);
    return save(purpose, clean, shifts.requireOpenShift());
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Receipt refund(Purpose purpose, Part part) {
    if (purpose.kind() != PaymentKind.REFUND || purpose.source() == null) {
      throw new BusinessRuleException(PaymentError.REFUND_KIND);
    }
    CleanPart clean = PaymentRules.clean(part);
    if (clean.tendered() != null) {
      throw new BusinessRuleException(PaymentError.TENDERED_NOT_CASH);
    }
    Optional<OpenShift> shift = shifts.requireOpenShift();
    if (clean.mode() == PaymentMode.CASH) {
      // K13 §5: cash can never go negative, so the drawer must hold the refund.
      OpenShift open =
          shift.orElseThrow(() -> new BusinessRuleException(PaymentError.CASH_REFUND_NEEDS_SHIFT));
      BigDecimal inDrawer = drawerCash(open.id());
      if (inDrawer.compareTo(clean.amount()) < 0) {
        throw new BusinessRuleException(PaymentError.NOT_ENOUGH_CASH, inDrawer.toPlainString());
      }
    }
    return save(purpose, List.of(clean), shift);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Receipt> receipt(String receiptNo) {
    List<PaymentStore.Line> lines = store.receipt(receiptNo);
    if (lines.isEmpty()) {
      return Optional.empty();
    }
    PaymentStore.Line first = lines.getFirst();
    List<ReceiptPart> parts =
        lines.stream()
            .map(
                l ->
                    new ReceiptPart(
                        l.partNo(),
                        l.mode(),
                        l.amount(),
                        l.tendered(),
                        l.changeGiven(),
                        l.reference()))
            .toList();
    return Optional.of(
        new Receipt(
            first.receiptNo(),
            first.kind(),
            first.source(),
            first.patientId(),
            first.refType(),
            first.refId(),
            lines.stream().map(PaymentStore.Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
            parts,
            first.paidAt(),
            first.businessDate(),
            first.userId(),
            first.shiftId()));
  }

  private BigDecimal drawerCash(long shiftId) {
    // The opening float is the shift's own figure; the store only sums the payments.
    return shiftOpening(shiftId).add(store.netCash(shiftId));
  }

  private BigDecimal shiftOpening(long shiftId) {
    return store.openingFloat(shiftId);
  }

  private Receipt save(Purpose purpose, List<CleanPart> parts, Optional<OpenShift> shift) {
    LocalDate day = businessDate.today();
    String receiptNo = numbers.next(NumberKey.RECEIPT, day);
    Counter counter = shift.map(OpenShift::counter).orElse(purpose.source().counter());
    LocalDateTime at = LocalDateTime.now(clock);
    store.insert(
        new PaymentStore.Header(
            receiptNo,
            purpose.kind(),
            purpose.source(),
            counter,
            purpose.patientId(),
            purpose.billId(),
            purpose.admissionId(),
            purpose.refType(),
            purpose.refId(),
            at,
            day,
            currentUser.id(),
            shift.map(OpenShift::id).orElse(null)),
        parts);
    log.info(
        "Payment saved receiptNo={} kind={} source={} inShift={}",
        receiptNo,
        purpose.kind(),
        purpose.source(),
        shift.isPresent());
    return receipt(receiptNo).orElseThrow();
  }
}
