package com.nallam.hms.pharmacy;

import static org.assertj.core.api.Assertions.assertThat;

import com.nallam.hms.pharmacy.domain.PharmacyRules;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** K10 §3: MRP includes GST, split back out; the bill rounds to the rupee. */
class PharmacyRulesTest {

  @Test
  void gstIsTakenOutOfTheMrp() {
    PharmacyRules.LineMoney m =
        PharmacyRules.line(new BigDecimal("10"), new BigDecimal("11.20"), new BigDecimal("12"));
    assertThat(m.amount()).isEqualByComparingTo("112.00");
    assertThat(m.taxable()).isEqualByComparingTo("100.00");
    assertThat(m.gst()).isEqualByComparingTo("12.00");
  }

  @Test
  void theBillIsRoundedToTheRupeeAndTheRoundOffShown() {
    PharmacyRules.Totals t =
        PharmacyRules.totals(List.of(new BigDecimal("45.40"), new BigDecimal("12.25")));
    assertThat(t.gross()).isEqualByComparingTo("57.65");
    assertThat(t.total()).isEqualByComparingTo("58.00");
    assertThat(t.roundOff()).isEqualByComparingTo("0.35");
  }

  @Test
  void aRefundIsTheLinePerUnitTimesUnitsBack() {
    assertThat(PharmacyRules.refund(new BigDecimal("100.00"), new BigDecimal("3"), BigDecimal.ONE))
        .isEqualByComparingTo("33.33");
  }

  @Test
  void onlyWholeUnitsAreSold() {
    assertThat(PharmacyRules.wholeUnits(new BigDecimal("2"))).isTrue();
    assertThat(PharmacyRules.wholeUnits(new BigDecimal("2.00"))).isTrue();
    assertThat(PharmacyRules.wholeUnits(new BigDecimal("1.5"))).isFalse();
    assertThat(PharmacyRules.wholeUnits(BigDecimal.ZERO)).isFalse();
  }

  @Test
  void paymentStatusFollowsWhatIsPaid() {
    assertThat(PharmacyRules.statusAfterPayment(BigDecimal.ZERO, BigDecimal.TEN))
        .isEqualTo("UNPAID");
    assertThat(PharmacyRules.statusAfterPayment(BigDecimal.ONE, BigDecimal.TEN))
        .isEqualTo("PARTIALLY_PAID");
    assertThat(PharmacyRules.statusAfterPayment(BigDecimal.TEN, BigDecimal.TEN)).isEqualTo("PAID");
  }
}
