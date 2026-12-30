package com.nallam.hms.common.lab.domain;

/**
 * Who may release a result (docs/modules/07-lab-part2.md slice L2c; LR-23, LR-28). One rule decides
 * for the service and for every screen, so no screen offers a Verify button that would fail.
 */
public final class LabVerifyRules {

  public enum Block {
    NONE,
    NOT_ENTERED,
    NOT_SIGNATORY,
    OWN_ENTRY,
    CALL_NEEDED
  }

  /** The hospital's three switches (source §38.7), all on unless the owner turns one off. */
  public record Policy(boolean signatoryOnly, boolean secondPerson, boolean callRequired) {}

  /** What is known about one test and the person looking at it. */
  public record Facts(
      boolean entered,
      boolean mayVerify,
      boolean signatory,
      boolean enteredOrCorrectedByMe,
      boolean critical,
      boolean informed) {}

  private LabVerifyRules() {}

  public static boolean callNeeded(Policy p, boolean critical, boolean informed) {
    return p.callRequired() && critical && !informed;
  }

  public static Block block(Policy p, Facts f) {
    if (!f.entered()) {
      return Block.NOT_ENTERED;
    }
    if (!f.mayVerify() || (p.signatoryOnly() && !f.signatory())) {
      return Block.NOT_SIGNATORY;
    }
    if (p.secondPerson() && f.enteredOrCorrectedByMe()) {
      return Block.OWN_ENTRY;
    }
    return callNeeded(p, f.critical(), f.informed()) ? Block.CALL_NEEDED : Block.NONE;
  }
}
