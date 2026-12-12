package com.nallam.hms.common.payments.api;

/** Why the money moved; REFUND is the only kind that goes out. */
public enum PaymentKind {
  PAYMENT,
  DEPOSIT,
  BALANCE,
  SETTLEMENT,
  REFUND;

  public boolean isOut() {
    return this == REFUND;
  }
}
