package com.nallam.hms.common.payments.api;

/** How the money moved. Only CASH goes into the drawer (K13 §2). */
public enum PaymentMode {
  CASH,
  UPI,
  CARD,
  OTHER
}
