package com.nallam.hms.common.bills.domain;

import java.util.Set;

/**
 * K07 §4 / K18. DISCOUNT_PENDING waits for the owner; CANCEL_PENDING waits for the cancel decision;
 * REFUND_DUE is approved and waits for the counter to pay the money back.
 */
public enum BillStatus {
  UNPAID,
  PARTIALLY_PAID,
  PAID,
  DISCOUNT_PENDING,
  CANCEL_PENDING,
  REFUND_DUE,
  CANCELLED;

  public Set<BillStatus> allowedNext() {
    return switch (this) {
      case DISCOUNT_PENDING -> Set.of(UNPAID);
      case UNPAID -> Set.of(PARTIALLY_PAID, PAID, CANCEL_PENDING);
      case PARTIALLY_PAID -> Set.of(PARTIALLY_PAID, PAID, CANCEL_PENDING);
      case PAID -> Set.of(CANCEL_PENDING);
      case CANCEL_PENDING -> Set.of(UNPAID, PARTIALLY_PAID, PAID, REFUND_DUE, CANCELLED);
      case REFUND_DUE -> Set.of(CANCELLED);
      case CANCELLED -> Set.of();
    };
  }

  public boolean canMoveTo(BillStatus next) {
    return allowedNext().contains(next);
  }

  public boolean takesPayment() {
    return this == UNPAID || this == PARTIALLY_PAID;
  }
}
