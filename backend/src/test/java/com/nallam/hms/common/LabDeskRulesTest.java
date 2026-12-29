package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.nallam.hms.common.lab.domain.LabDeskRules;
import com.nallam.hms.common.lab.domain.LabDeskRules.Facts;
import com.nallam.hms.common.lab.domain.LabDeskRules.Point;
import com.nallam.hms.common.lab.domain.LabDeskRules.Stage;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Lab Part 2, slice L2a: the payment gate (LR-3), the worklist steps and the queue (K11 §5–§6). */
class LabDeskRulesTest {

  private static Facts facts(String bill, String credit, boolean released, int collected) {
    return new Facts(true, bill, credit, released, 2, collected, 0);
  }

  @Test
  void theGateOpensOnlyWhenPaidCreditApprovedOrEmergency() {
    assertThat(LabDeskRules.gate(facts("PAID", null, true, 0)).label()).isEqualTo("Paid");
    assertThat(LabDeskRules.gate(facts("PAID", null, true, 0)).cleared()).isTrue();
    assertThat(LabDeskRules.gate(facts("UNPAID", "APPROVED", true, 0)).label())
        .isEqualTo("Credit approved");
    assertThat(LabDeskRules.gate(facts("UNPAID", "EMERGENCY", true, 0)).label())
        .isEqualTo("Emergency");
    assertThat(LabDeskRules.gate(facts("UNPAID", "PENDING", false, 0)).label())
        .isEqualTo("Credit awaiting owner");
    assertThat(LabDeskRules.gate(facts("PARTIALLY_PAID", null, false, 0)).label())
        .isEqualTo("Payment pending");
    assertThat(LabDeskRules.gate(facts("PARTIALLY_PAID", null, false, 0)).cleared()).isFalse();
  }

  @Test
  void aBillBeingCancelledOrACancelledVisitNeverClears() {
    assertThat(LabDeskRules.gate(facts("CANCEL_PENDING", null, true, 0)).cleared()).isFalse();
    assertThat(LabDeskRules.gate(facts("CANCEL_PENDING", null, true, 0)).label())
        .isEqualTo("Bill being cancelled");
    Facts cancelled = new Facts(false, "PAID", null, true, 2, 0, 0);
    assertThat(LabDeskRules.gate(cancelled).label()).isEqualTo("Cancelled");
    assertThat(LabDeskRules.stage(cancelled)).isEqualTo(Stage.NONE);
  }

  @Test
  void aVisitWaitsOnHoldThenToCollectThenToReceive() {
    assertThat(LabDeskRules.stage(facts("UNPAID", null, false, 0))).isEqualTo(Stage.HOLD);
    assertThat(LabDeskRules.stage(facts("PAID", null, true, 1))).isEqualTo(Stage.COLLECT);
    Facts drawn = new Facts(true, "PAID", null, true, 2, 2, 2);
    assertThat(LabDeskRules.stage(drawn)).isEqualTo(Stage.RECEIVE);
    assertThat(LabDeskRules.stage(new Facts(true, "PAID", null, true, 2, 2, 0)))
        .isEqualTo(Stage.NONE);
  }

  @Test
  void theScreenShowsClearedCounterTokensOnlyNeverCasualty() {
    Facts paid = facts("PAID", null, true, 0);
    assertThat(LabDeskRules.onDisplay(paid, Point.OPD)).isTrue();
    assertThat(LabDeskRules.onDisplay(paid, Point.CASUALTY)).isFalse();
    assertThat(LabDeskRules.onDisplay(facts("UNPAID", null, false, 0), Point.OPD)).isFalse();
    assertThat(LabDeskRules.point("EMERGENCY")).isEqualTo(Point.CASUALTY);
    assertThat(LabDeskRules.point(null)).isEqualTo(Point.OPD);
  }

  private record V(long id, Priority priority, String token) {}

  @Test
  void theQueueIsStatThenUrgentThenRoutineThenByToken() {
    List<V> list =
        new ArrayList<>(
            List.of(
                new V(1, Priority.ROUTINE, "L-002"),
                new V(2, Priority.URGENT, "L-009"),
                new V(3, Priority.ROUTINE, "L-001"),
                new V(4, Priority.STAT, "L-012")));
    list.sort(LabDeskRules.queue(V::priority, V::token, V::id));
    assertThat(list).extracting(V::id).containsExactly(4L, 2L, 3L, 1L);
  }
}
