package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.nallam.hms.common.bills.domain.BillStatus;
import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import com.nallam.hms.common.services.domain.ServiceRules;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** K08 §1 access table and D-056 (categories, one unit one item). */
class ServiceRulesTest {

  @ParameterizedTest
  @CsvSource({
    "INVESTIGATION, SERVICE",
    "PROCEDURE, SERVICE",
    "NURSING_SERVICE, SERVICE",
    "OTHER, SERVICE",
    "LAB, LAB"
  })
  void counterAndLabCategoriesMakeOrderItems(String category, ItemKind kind) {
    assertThat(ServiceRules.kindFor(category)).isEqualTo(kind);
  }

  @ParameterizedTest
  @CsvSource({"CONSULTATION", "BED", "OT", "NURSING"})
  void otherCategoriesMakeNoOrderItem(String category) {
    assertThat(ServiceRules.kindFor(category)).isNull();
  }

  @Test
  void onlyWholeUnitsCount() {
    assertThat(ServiceRules.wholeUnits(new BigDecimal("2"))).isTrue();
    assertThat(ServiceRules.wholeUnits(new BigDecimal("2.00"))).isTrue();
    assertThat(ServiceRules.wholeUnits(new BigDecimal("1.5"))).isFalse();
    assertThat(ServiceRules.wholeUnits(BigDecimal.ZERO)).isFalse();
    assertThat(ServiceRules.wholeUnits(null)).isFalse();
  }

  @Test
  void aPaidBillReleasesTheWork() {
    ServiceRules.Access a = ServiceRules.access(ItemStatus.PAID, BillStatus.PAID, null);
    assertThat(a.ok()).isTrue();
    assertThat(a.label()).isEqualTo("Paid");
  }

  @Test
  void approvedAndEmergencyCreditReleaseTheWorkWithABalanceLeft() {
    assertThat(ServiceRules.access(ItemStatus.PAID, BillStatus.UNPAID, "APPROVED"))
        .extracting(ServiceRules.Access::label, ServiceRules.Access::ok)
        .containsExactly("Credit approved", true);
    assertThat(ServiceRules.access(ItemStatus.PAID, BillStatus.PARTIALLY_PAID, "EMERGENCY"))
        .extracting(ServiceRules.Access::label, ServiceRules.Access::ok)
        .containsExactly("Emergency", true);
  }

  @Test
  void creditWaitingForTheOwnerOrABalanceBlocksTheWork() {
    assertThat(ServiceRules.access(ItemStatus.BILLED, BillStatus.UNPAID, "PENDING"))
        .extracting(ServiceRules.Access::label, ServiceRules.Access::ok)
        .containsExactly("Credit awaiting owner", false);
    assertThat(ServiceRules.access(ItemStatus.BILLED, BillStatus.PARTIALLY_PAID, null))
        .extracting(ServiceRules.Access::label, ServiceRules.Access::ok)
        .containsExactly("Payment pending", false);
    assertThat(ServiceRules.access(ItemStatus.BILLED, BillStatus.UNPAID, "REJECTED").ok())
        .isFalse();
  }

  @Test
  void notBilledCancelledDoneOrABillBeingCancelledBlockTheWork() {
    assertThat(ServiceRules.access(ItemStatus.REQUESTED, null, null).label())
        .isEqualTo("Not billed");
    assertThat(ServiceRules.access(ItemStatus.CANCELLED, BillStatus.CANCELLED, null).label())
        .isEqualTo("Cancelled");
    assertThat(ServiceRules.access(ItemStatus.COMPLETED, BillStatus.PAID, null).ok()).isFalse();
    for (BillStatus s :
        new BillStatus[] {BillStatus.CANCEL_PENDING, BillStatus.REFUND_DUE, BillStatus.CANCELLED}) {
      assertThat(ServiceRules.access(ItemStatus.PAID, s, null))
          .extracting(ServiceRules.Access::label, ServiceRules.Access::ok)
          .containsExactly("Bill being cancelled", false);
    }
  }

  @Test
  void anItemStillOnHoldIsNotReleasedEvenOnAPaidBill() {
    assertThat(ServiceRules.access(ItemStatus.BILLED, BillStatus.PAID, null).ok()).isFalse();
  }

  @Test
  void textIsTidiedAndCut() {
    assertThat(ServiceRules.tidy("  ECG   done \n normal ", 300)).isEqualTo("ECG done normal");
    assertThat(ServiceRules.tidy("   ", 300)).isNull();
    assertThat(ServiceRules.tidy("abcdef", 3)).isEqualTo("abc");
  }
}
