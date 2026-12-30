package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.nallam.hms.common.lab.domain.LabStockRules;
import com.nallam.hms.common.lab.domain.LabStockRules.Totals;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Lab stock arithmetic (source §16.6, §16.9): use-by, unexplained use and efficiency. */
class LabStockRulesTest {

  private static BigDecimal n(String v) {
    return new BigDecimal(v);
  }

  @Test
  void anOpenedPackLastsUntilItsDaysOrItsExpiryWhicheverComesFirst() {
    LocalDate day = LocalDate.of(2026, 12, 1);
    LocalDate far = LocalDate.of(2027, 6, 1);
    assertThat(LabStockRules.useBy(day, 30, far)).isEqualTo(LocalDate.of(2026, 12, 31));
    assertThat(LabStockRules.useBy(day, 30, day.plusDays(5))).isEqualTo(day.plusDays(5));
    assertThat(LabStockRules.useBy(day, null, far)).isEqualTo(far);
    assertThat(LabStockRules.useBy(day, null, null)).isNull();
  }

  @Test
  void usedVersusBilledFollowsTheFormulas() {
    Totals t = new Totals(n("10"), n("8"), n("9"), n("1"), n("1"), n("2"), n("3"));
    assertThat(LabStockRules.unexplained(t)).isEqualByComparingTo("1");
    assertThat(LabStockRules.consumed(t)).isEqualByComparingTo("16");
    assertThat(LabStockRules.efficiency(t)).isEqualByComparingTo("50");
    Totals none = new Totals(n("0"), n("0"), n("0"), n("0"), n("0"), n("0"), n("0"));
    assertThat(LabStockRules.efficiency(none)).isNull();
  }

  @Test
  void aQuantityIsAboveZeroWithAtMostTwoDecimals() {
    assertThat(LabStockRules.validQty(n("0.25"))).isTrue();
    assertThat(LabStockRules.validQty(n("0"))).isFalse();
    assertThat(LabStockRules.validQty(n("1.234"))).isFalse();
    assertThat(LabStockRules.validQty(null)).isFalse();
  }
}
