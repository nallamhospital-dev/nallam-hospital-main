package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.common.lab.domain.LabResultRules;
import com.nallam.hms.common.lab.domain.LabResultRules.Applied;
import com.nallam.hms.masters.api.LabTestCatalog.ParameterRef;
import com.nallam.hms.masters.api.LabTestCatalog.RangeRef;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Lab Part 2, slice L2b: the range used (LR-29), the flags (source §13.2) and valid results. */
class LabResultRulesTest {

  private static BigDecimal n(String v) {
    return v == null ? null : new BigDecimal(v);
  }

  private static RangeRef range(
      String label, String sex, int from, Integer to, boolean preg, String low, String high) {
    return new RangeRef(label, sex, from, to, preg, n(low), n(high), null, null);
  }

  private static final ParameterRef HB =
      new ParameterRef(
          "Haemoglobin",
          "NUM",
          "g/dL",
          n("13"),
          n("17"),
          n("7"),
          n("20"),
          null,
          List.of(
              range("Child 1–12 y", "ANY", 365, 12 * 365, false, "11", "14"),
              range("Adult female", "F", 12 * 365 + 1, null, false, "12", "15"),
              range("Pregnancy", "F", 12 * 365 + 1, 55 * 365, true, "11", "14")));

  @Test
  void theMostSpecificRangeIsUsedAndFrozenWithItsName() {
    Applied child = LabResultRules.apply(HB, "F", 4 * 365, null);
    assertThat(child.rangeLabel()).isEqualTo("Child 1–12 y");
    assertThat(LabResultRules.flag(child, "11.6")).isEmpty();
    Applied woman = LabResultRules.apply(HB, "F", 25 * 365, false);
    assertThat(woman.rangeLabel()).isEqualTo("Adult female");
    assertThat(LabResultRules.flag(woman, "11.6")).isEqualTo("L");
    Applied pregnant = LabResultRules.apply(HB, "F", 25 * 365, true);
    assertThat(pregnant.rangeLabel()).isEqualTo("Pregnancy");
    assertThat(LabResultRules.flag(pregnant, "11.3")).isEmpty();
    assertThat(pregnant.critLow()).isEqualByComparingTo("7");
    assertThat(LabResultRules.rangeText(pregnant)).isEqualTo("11 – 14 (Pregnancy)");
  }

  @Test
  void noMatchOrUnknownAgeUsesTheDefaultLimits() {
    Applied man = LabResultRules.apply(HB, "M", 40 * 365, null);
    assertThat(man.rangeLabel()).isNull();
    assertThat(man.low()).isEqualByComparingTo("13");
    assertThat(LabResultRules.apply(HB, "F", null, null).rangeLabel()).isNull();
    assertThat(LabResultRules.rangeText(man)).isEqualTo("13 – 17");
  }

  @Test
  void numericFlagsFollowTheExactOrder() {
    Applied a = LabResultRules.apply(HB, "M", 40 * 365, null);
    assertThat(LabResultRules.flag(a, "6.5")).isEqualTo("LL");
    assertThat(LabResultRules.flag(a, "21")).isEqualTo("HH");
    assertThat(LabResultRules.flag(a, "12.9")).isEqualTo("L");
    assertThat(LabResultRules.flag(a, "17.1")).isEqualTo("H");
    assertThat(LabResultRules.flag(a, "15")).isEmpty();
    assertThat(LabResultRules.critical("LL")).isTrue();
    assertThat(LabResultRules.critical("L")).isFalse();
  }

  @Test
  void aTextResultNotMatchingTheExpectedOneIsAbnormal() {
    Applied t = new Applied("Sugar", "TEXT", null, null, null, null, null, "Nil", null);
    assertThat(LabResultRules.flag(t, " nil ")).isEmpty();
    assertThat(LabResultRules.flag(t, "Trace")).isEqualTo("A");
  }

  @Test
  void everyRowNeedsAResultAndNumbersMustBeNumbers() {
    Applied a = LabResultRules.apply(HB, "M", 40 * 365, null);
    assertThatThrownBy(() -> LabResultRules.clean(a, " "))
        .isInstanceOf(BusinessRuleException.class)
        .hasMessageContaining("Haemoglobin");
    assertThatThrownBy(() -> LabResultRules.clean(a, "high"))
        .isInstanceOf(BusinessRuleException.class);
    assertThat(LabResultRules.clean(a, " 14.2 ")).isEqualTo("14.2");
    for (String bad : List.of("6,5", "1e9", "14.", "1.23456", "12 3")) {
      assertThatThrownBy(() -> LabResultRules.clean(a, bad))
          .as(bad)
          .isInstanceOf(BusinessRuleException.class);
    }
    assertThat(LabResultRules.number(a, "1,50,000")).isEqualByComparingTo("150000");
  }

  @Test
  void ageIsCountedInDaysOnTheCollectionDate() {
    assertThat(LabResultRules.ageDays(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31)))
        .isEqualTo(30);
    assertThat(LabResultRules.ageDays(null, LocalDate.of(2026, 1, 31))).isNull();
    assertThat(
            LabResultRules.changes(
                List.of(LabResultRules.apply(HB, "M", 1, null)),
                Map.of("Haemoglobin", "4.8"),
                Map.of("Haemoglobin", "1.8")))
        .containsExactly("Haemoglobin 4.8 → 1.8");
  }
}
