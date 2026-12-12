package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.common.bills.domain.BillRules;
import com.nallam.hms.common.bills.domain.BillStatus;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The bill's arithmetic and states (K07 §1, §4, §9). */
class BillRulesTest {

  private static BigDecimal m(String v) {
    return new BigDecimal(v);
  }

  @ParameterizedTest(name = "lines {0} − discount {1} → net {2}, round-off {3}, payable {4}")
  @CsvSource({
    "300;450, 0, 750.00, 0.00, 750.00",
    "218.28, 21.83, 196.45, -0.45, 196.00",
    "100.50, 0, 100.50, 0.50, 101.00",
    "1300, 130, 1170.00, 0.00, 1170.00",
    "0, 0, 0.00, 0.00, 0.00"
  })
  void totalsRoundToTheNearestRupee(
      String lines, String discount, String net, String roundOff, String payable) {
    List<BigDecimal> amounts =
        java.util.Arrays.stream(lines.split(";")).map(BigDecimal::new).toList();
    BillRules.Totals t = BillRules.totals(amounts, m(discount));
    assertThat(t.net()).isEqualByComparingTo(net);
    assertThat(t.roundOff()).isEqualByComparingTo(roundOff);
    assertThat(t.payable()).isEqualByComparingTo(payable);
  }

  @Test
  void aDiscountStaysBetweenZeroAndTheTotal() {
    assertThatThrownBy(() -> BillRules.totals(List.of(m("100")), m("100.01")))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> BillRules.totals(List.of(m("100")), m("-1")))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> BillRules.totals(List.of(m("100")), m("1.005")))
        .isInstanceOf(BusinessRuleException.class);
  }

  @ParameterizedTest(name = "discount {0} of {1} at limit {2}% needs approval: {3}")
  @CsvSource({
    "100, 1000, 10, false",
    "100.10, 1000, 10, true",
    "0, 0, 10, false",
    "50, 400, 10, true"
  })
  void aboveTheLimitTheOwnerDecides(String d, String gross, String limit, boolean needs) {
    assertThat(BillRules.needsApproval(BillRules.percent(m(d), m(gross)), m(limit)))
        .isEqualTo(needs);
  }

  @ParameterizedTest(name = "qty {0} is refused")
  @CsvSource({"0", "-1", "1.5", "101"})
  void quantitiesAreWholeNumbersFromOneToHundred(String qty) {
    assertThatThrownBy(() -> BillRules.checkQty(1, m(qty)))
        .isInstanceOf(BusinessRuleException.class);
  }

  @ParameterizedTest(name = "paid {0} of {1} → {2}")
  @CsvSource({"0, 500, UNPAID", "200, 500, PARTIALLY_PAID", "500, 500, PAID"})
  void statusFollowsWhatWasPaid(String paid, String payable, BillStatus status) {
    assertThat(BillRules.statusAfterPayment(m(paid), m(payable))).isEqualTo(status);
  }

  @ParameterizedTest(name = "bill {0} → {1}: {2}")
  @CsvSource({
    "DISCOUNT_PENDING, UNPAID, true",
    "DISCOUNT_PENDING, PAID, false",
    "UNPAID, CANCEL_PENDING, true",
    "PAID, CANCEL_PENDING, true",
    "PAID, UNPAID, false",
    "CANCEL_PENDING, REFUND_DUE, true",
    "REFUND_DUE, CANCELLED, true",
    "CANCELLED, UNPAID, false"
  })
  void billMovesFollowK18(BillStatus from, BillStatus to, boolean allowed) {
    assertThat(from.canMoveTo(to)).isEqualTo(allowed);
  }
}
