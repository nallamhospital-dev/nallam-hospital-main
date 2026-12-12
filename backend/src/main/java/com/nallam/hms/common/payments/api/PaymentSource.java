package com.nallam.hms.common.payments.api;

import com.nallam.hms.common.shifts.api.Counter;

/** Which desk's work it pays for (K07 §8 receipt sources, plus the pharmacy ledger, D-043). */
public enum PaymentSource {
  REG,
  OP,
  IP,
  HB,
  PHARMACY;

  /** The counter a payment belongs to when it is taken outside any shift. */
  public Counter counter() {
    return this == PHARMACY ? Counter.PHARMACY : Counter.MAIN;
  }
}
