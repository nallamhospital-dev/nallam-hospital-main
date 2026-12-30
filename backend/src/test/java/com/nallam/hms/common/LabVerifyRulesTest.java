package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.nallam.hms.common.lab.domain.LabVerifyRules;
import com.nallam.hms.common.lab.domain.LabVerifyRules.Block;
import com.nallam.hms.common.lab.domain.LabVerifyRules.Facts;
import com.nallam.hms.common.lab.domain.LabVerifyRules.Policy;
import org.junit.jupiter.api.Test;

/** Lab Part 2, slice L2c: who may release a result (LR-23) and the critical call (LR-28). */
class LabVerifyRulesTest {

  private static final Policy ALL_ON = new Policy(true, true, true);

  private static Facts facts(
      boolean entered, boolean may, boolean sign, boolean mine, boolean crit, boolean told) {
    return new Facts(entered, may, sign, mine, crit, told);
  }

  @Test
  void onlyAnotherSignatoryMayVerifyAndACriticalValueNeedsTheCallFirst() {
    assertThat(LabVerifyRules.block(ALL_ON, facts(false, true, true, false, false, false)))
        .isEqualTo(Block.NOT_ENTERED);
    assertThat(LabVerifyRules.block(ALL_ON, facts(true, true, false, false, false, false)))
        .isEqualTo(Block.NOT_SIGNATORY);
    assertThat(LabVerifyRules.block(ALL_ON, facts(true, true, true, true, false, false)))
        .isEqualTo(Block.OWN_ENTRY);
    assertThat(LabVerifyRules.block(ALL_ON, facts(true, true, true, false, true, false)))
        .isEqualTo(Block.CALL_NEEDED);
    assertThat(LabVerifyRules.block(ALL_ON, facts(true, true, true, false, true, true)))
        .isEqualTo(Block.NONE);
  }

  @Test
  void eachRuleCanBeSwitchedOffButThePermissionNever() {
    Policy off = new Policy(false, false, false);
    assertThat(LabVerifyRules.block(off, facts(true, true, false, true, true, false)))
        .isEqualTo(Block.NONE);
    assertThat(LabVerifyRules.block(off, facts(true, false, true, false, false, false)))
        .isEqualTo(Block.NOT_SIGNATORY);
  }
}
