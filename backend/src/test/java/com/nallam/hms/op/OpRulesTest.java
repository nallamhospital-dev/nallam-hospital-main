package com.nallam.hms.op;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.op.domain.OpRules;
import com.nallam.hms.op.domain.OpRules.PaidVisit;
import com.nallam.hms.op.domain.OpRules.VisitType;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** K05 §3 table: the 48-hour free return, revisit and new fees, emergency first. */
class OpRulesTest {

  private static final BigDecimal NEW = new BigDecimal("500.00");
  private static final BigDecimal REVISIT = new BigDecimal("250.00");
  private static final BigDecimal EMERGENCY = new BigDecimal("600.00");
  private static final LocalDateTime MONDAY_10 = LocalDateTime.of(2026, 12, 14, 10, 0);

  private static OpRules.Decision at(LocalDateTime now, long dept, boolean seen) {
    return OpRules.decide(
        false, EMERGENCY, dept, now, List.of(new PaidVisit(1, MONDAY_10)), 48, seen, NEW, REVISIT);
  }

  @Test
  void aReturnWithinFortyEightHoursInTheSameDepartmentIsFree() {
    assertThat(at(MONDAY_10.plusHours(32), 1, true).type()).isEqualTo(VisitType.FOLLOW_UP);
    assertThat(at(MONDAY_10.plusHours(48), 1, true).fee()).isEqualByComparingTo("0");
  }

  @Test
  void afterFortyEightHoursTheRevisitFeeIsCharged() {
    OpRules.Decision d = at(MONDAY_10.plusHours(49), 1, true);
    assertThat(d.type()).isEqualTo(VisitType.REVISIT);
    assertThat(d.fee()).isEqualByComparingTo("250");
  }

  @Test
  void anotherDepartmentIsANewVisit() {
    OpRules.Decision d = at(MONDAY_10.plusHours(24), 2, false);
    assertThat(d.type()).isEqualTo(VisitType.NEW);
    assertThat(d.fee()).isEqualByComparingTo("500");
  }

  @Test
  void anEmergencyIsAlwaysCharged() {
    OpRules.Decision d =
        OpRules.decide(
            true,
            EMERGENCY,
            1,
            MONDAY_10.plusHours(2),
            List.of(new PaidVisit(1, MONDAY_10)),
            48,
            true,
            NEW,
            REVISIT);
    assertThat(d.type()).isEqualTo(VisitType.EMERGENCY);
    assertThat(d.fee()).isEqualByComparingTo("600");
  }

  @Test
  void tokensCarryTheDepartmentCode() {
    assertThat(OpRules.token("GM", 12)).isEqualTo("GM-012");
    assertThat(OpRules.token("", 3)).isEqualTo("OP-003");
  }

  @Test
  void vitalsAreCheckedAndTheBmiIsWorkedOut() {
    Map<String, String> v =
        OpRules.vitals(Map.of("bp", "120/80", "weight", "70", "height", "175", "spo2", "98"));
    assertThat(v).containsEntry("bmi", "22.9");
    assertThatThrownBy(() -> OpRules.vitals(Map.of("bp", "80/120")))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> OpRules.vitals(Map.of("spo2", "40")))
        .isInstanceOf(BusinessRuleException.class);
    assertThatThrownBy(() -> OpRules.vitals(Map.of())).isInstanceOf(BusinessRuleException.class);
  }

  @Test
  void aSkippedPatientMovesThreePlacesBack() {
    List<Integer> queue = List.of(1000, 2000, 3000, 4000, 5000, 6000);
    int moved = OpRules.orderAfterSkip(queue, 1000, 3);
    assertThat(moved).isGreaterThan(4000).isLessThan(5000);
    assertThat(OpRules.orderAfterSkip(List.of(1000, 2000), 1000, 3)).isEqualTo(3000);
  }

  @Test
  void thePrescribedQuantityIsDosesPerDayTimesDays() {
    assertThat(OpRules.quantity("1-0-1", 5)).isEqualByComparingTo("10");
    assertThat(OpRules.quantity("1-1-1-1", 3)).isEqualByComparingTo("12");
    assertThat(OpRules.quantity("SOS", 3)).isEqualByComparingTo("3");
  }
}
