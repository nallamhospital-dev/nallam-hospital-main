package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.common.approvals.domain.ApprovalStatus;
import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import com.nallam.hms.common.orders.api.OrderEnums.OrderStatus;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import com.nallam.hms.common.orders.api.OrderEnums.Source;
import com.nallam.hms.common.orders.api.OrderService.NewItem;
import com.nallam.hms.common.orders.api.OrderService.NewOrder;
import com.nallam.hms.common.orders.domain.OrderRules;
import com.nallam.hms.common.payments.api.PaymentMode;
import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.common.payments.domain.PaymentRules;
import com.nallam.hms.common.shifts.domain.CashRules;
import com.nallam.hms.common.shifts.domain.ShiftStatus;
import com.nallam.hms.common.stock.api.StockLedger.BatchStock;
import com.nallam.hms.common.stock.domain.StockRules;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The common boxes' pure rules (K13, K18, K19 §7, ER §3), one table per rule. */
class CommonRulesTest {

  private static BigDecimal money(String v) {
    return new BigDecimal(v);
  }

  @ParameterizedTest(name = "float {0} + cash in {1} − cash out {2} = {3}")
  @CsvSource({
    "1000, 0, 0, 1000.00",
    "1000, 2500.50, 0, 3500.50",
    "1000, 2500, 300, 3200.00",
    "0, 100, 100, 0.00"
  })
  void expectedCashIsFloatPlusCashInMinusCashOut(
      String opening, String in, String out, String expected) {
    assertThat(CashRules.expectedCash(money(opening), money(in), money(out)))
        .isEqualByComparingTo(expected);
  }

  @ParameterizedTest(name = "difference {0}, tolerance {1} → note needed: {2}")
  @CsvSource({
    "0, 50, false",
    "50, 50, false",
    "-50, 50, false",
    "50.01, 50, true",
    "-51, 50, true"
  })
  void aDifferenceAboveTheToleranceNeedsANote(String diff, String tol, boolean needed) {
    assertThat(CashRules.noteRequired(money(diff), money(tol))).isEqualTo(needed);
  }

  @Test
  void denominationTotalCountsOnlyListedNotesAsWholeNumbers() {
    List<Integer> notes = CashRules.DEFAULT_DENOMINATIONS;
    assertThat(CashRules.denominationTotal(Map.of(500, 2, 100, 3, 1, 7), notes))
        .isEqualByComparingTo("1307");
    assertThat(CashRules.denominationTotal(Map.of(), notes)).isEqualByComparingTo("0");
    assertThatThrownBy(() -> CashRules.denominationTotal(Map.of(2000, 1), notes))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> CashRules.denominationTotal(Map.of(100, -1), notes))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> CashRules.denominationTotal(Map.of(100, 1_000_000), notes))
        .isInstanceOf(BusinessRuleException.class);
  }

  @Test
  void brokenSettingsFallBackToTheStandardLists() {
    assertThat(CashRules.denominations("200, 500,10")).containsExactly(500, 200, 10);
    assertThat(CashRules.denominations("500,abc")).isEqualTo(CashRules.DEFAULT_DENOMINATIONS);
    assertThat(CashRules.denominations("500,500")).isEqualTo(CashRules.DEFAULT_DENOMINATIONS);
    assertThat(CashRules.slots("Day 08-20,Night 20-08"))
        .extracting(CashRules.Slot::name)
        .containsExactly("Day", "Night");
    assertThat(CashRules.slots("Morning")).isEqualTo(CashRules.DEFAULT_SLOTS);
  }

  @ParameterizedTest(name = "{0}:00 is the {1} shift")
  @CsvSource({"8, Morning", "13, Morning", "14, Evening", "19, Evening", "20, Night", "2, Night"})
  void theNightShiftRunsPastMidnight(int hour, String slot) {
    assertThat(CashRules.slotAt(CashRules.DEFAULT_SLOTS, hour).name()).isEqualTo(slot);
  }

  @ParameterizedTest(name = "shift {0} → {1}: {2}")
  @CsvSource({
    "OPEN, CLOSED, true",
    "OPEN, HANDOVER_PENDING, true",
    "OPEN, VERIFIED, false",
    "HANDOVER_PENDING, HANDED_OVER, true",
    "HANDOVER_PENDING, OPEN, true",
    "HANDOVER_PENDING, CLOSED, false",
    "HANDED_OVER, VERIFIED, true",
    "CLOSED, VERIFIED, true",
    "CLOSED, OPEN, false",
    "VERIFIED, OPEN, false"
  })
  void shiftMovesFollowK18(ShiftStatus from, ShiftStatus to, boolean allowed) {
    assertThat(from.canMoveTo(to)).isEqualTo(allowed);
  }

  @ParameterizedTest(name = "approval {0} → {1}: {2}")
  @CsvSource({
    "PENDING, APPROVED, true",
    "PENDING, REJECTED, true",
    "PENDING, WITHDRAWN, true",
    "APPROVED, REJECTED, false",
    "REJECTED, APPROVED, false",
    "WITHDRAWN, PENDING, false"
  })
  void decidedApprovalsNeverChangeAgain(ApprovalStatus from, ApprovalStatus to, boolean allowed) {
    assertThat(from.canMoveTo(to)).isEqualTo(allowed);
  }

  @ParameterizedTest(name = "order line {0} → {1}: {2}")
  @CsvSource({
    "REQUESTED, BILLED, true",
    "REQUESTED, COMPLETED, false",
    "BILLED, PAID, true",
    "PAID, IN_PROGRESS, true",
    "PAID, COMPLETED, true",
    "IN_PROGRESS, CANCELLED, false",
    "COMPLETED, CANCELLED, false"
  })
  void orderLinesMoveForwardAndCancelOnlyBeforeWork(
      ItemStatus from, ItemStatus to, boolean allowed) {
    assertThat(from.canMoveTo(to)).isEqualTo(allowed);
  }

  @Test
  void anOrderFollowsItsLines() {
    assertThat(OrderRules.statusOf(List.of(ItemStatus.COMPLETED, ItemStatus.PAID)))
        .isEqualTo(OrderStatus.OPEN);
    assertThat(OrderRules.statusOf(List.of(ItemStatus.COMPLETED, ItemStatus.CANCELLED)))
        .isEqualTo(OrderStatus.COMPLETED);
    assertThat(OrderRules.statusOf(List.of(ItemStatus.CANCELLED, ItemStatus.CANCELLED)))
        .isEqualTo(OrderStatus.CANCELLED);
  }

  @Test
  void aMedicineLineNeedsAnItemAndATestLineAPriceListEntry() {
    NewItem drug = new NewItem(ItemKind.DRUG, null, 5L, BigDecimal.TEN, "1-0-1 x 5 days");
    NewItem test = new NewItem(ItemKind.LAB, 7L, null, BigDecimal.ONE, null);
    OrderRules.check(order(List.of(drug, test)));
    for (NewItem bad :
        List.of(
            new NewItem(ItemKind.DRUG, 7L, null, BigDecimal.ONE, null),
            new NewItem(ItemKind.LAB, 7L, 5L, BigDecimal.ONE, null),
            new NewItem(ItemKind.SERVICE, 7L, null, BigDecimal.ZERO, null),
            new NewItem(ItemKind.SERVICE, 7L, null, new BigDecimal("1.234"), null))) {
      assertThatThrownBy(() -> OrderRules.check(order(List.of(bad))))
          .isInstanceOf(BusinessRuleException.class);
    }
    assertThatThrownBy(() -> OrderRules.check(order(List.of())))
        .isInstanceOf(BusinessRuleException.class);
  }

  private static NewOrder order(List<NewItem> items) {
    return new NewOrder(1, Source.OP, null, null, null, null, Priority.ROUTINE, null, items);
  }

  @Test
  void paymentPartsAreCheckedAndTheChangeWorkedOut() {
    List<PaymentRules.CleanPart> parts =
        PaymentRules.clean(
            List.of(
                new Part(PaymentMode.CASH, money("60"), money("100"), null),
                new Part(PaymentMode.UPI, money("40.50"), null, "UPI-4471882")));
    assertThat(parts.get(0).changeGiven()).isEqualByComparingTo("40");
    assertThat(PaymentRules.total(parts)).isEqualByComparingTo("100.50");
  }

  @ParameterizedTest(name = "{0} ₹{1} tendered {2} ref {3} is refused")
  @CsvSource({
    "CASH, 0, , ",
    "CASH, -5, , ",
    "CASH, 10.005, , ",
    "CASH, 1000000.01, , ",
    "CASH, 100, 50, ",
    "UPI, 100, , ",
    "UPI, 100, , ab",
    "CARD, 100, 200, 1234"
  })
  void badPaymentsAreRefused(PaymentMode mode, String amount, String tendered, String ref) {
    Part part = new Part(mode, money(amount), tendered == null ? null : money(tendered), ref);
    assertThatThrownBy(() -> PaymentRules.clean(part)).isInstanceOf(BusinessRuleException.class);
  }

  @Test
  void aReceiptHasOneToFourParts() {
    Part p = new Part(PaymentMode.CASH, BigDecimal.ONE, null, null);
    assertThatThrownBy(() -> PaymentRules.clean(List.of()))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> PaymentRules.clean(List.of(p, p, p, p, p)))
        .isInstanceOf(BusinessRuleException.class);
  }

  @ParameterizedTest(name = "balance {0}, in {1}, out {2} → {3}")
  @CsvSource({"0, 10, , 10", "10, , 4, 6", "10, , 10, 0", "2.5, 0.5, , 3.0"})
  void stockBalanceMovesByInMinusOut(String balance, String in, String out, String after) {
    BigDecimal change =
        StockRules.change(in == null ? null : money(in), out == null ? null : money(out));
    assertThat(StockRules.apply(money(balance), change)).isEqualByComparingTo(after);
  }

  @Test
  void stockNeverGoesBelowZeroAndAMovementIsInOrOut() {
    assertThatThrownBy(() -> StockRules.apply(money("3"), money("-4")))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> StockRules.change(money("1"), money("1")))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> StockRules.change(null, null))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> StockRules.change(money("-1"), null))
        .isInstanceOf(BusinessRuleException.class);
  }

  @Test
  void fefoPicksTheEarliestUnexpiredBatchesUntilTheNeedIsCovered() {
    LocalDate today = LocalDate.of(2026, 12, 13);
    List<BatchStock> batches =
        List.of(
            new BatchStock(1, "LATE", LocalDate.of(2027, 6, 1), money("50")),
            new BatchStock(2, "SOON", LocalDate.of(2027, 1, 1), money("5")),
            new BatchStock(3, "GONE", LocalDate.of(2026, 12, 1), money("100")),
            new BatchStock(4, "NONE", null, money("9")),
            new BatchStock(5, "EMPTY", LocalDate.of(2026, 12, 20), BigDecimal.ZERO));
    assertThat(StockRules.fefo(batches, today, money("8")))
        .extracting(BatchStock::batchNo)
        .containsExactly("SOON", "LATE");
    assertThat(StockRules.fefo(batches, today, null))
        .extracting(BatchStock::batchNo)
        .containsExactly("SOON", "LATE", "NONE");
  }
}
