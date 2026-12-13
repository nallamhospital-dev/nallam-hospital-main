package com.nallam.hms.common.stock.api;

/** Why stock moved (ER §3). New values are added at the end, never renamed (they are stored). */
public enum MovementType {
  GRN,
  TRANSFER_OUT,
  TRANSFER_IN,
  SALE,
  RETURN,
  IP_ISSUE,
  IP_RETURN,
  LAB_USE,
  ADJUSTMENT,
  EXPIRY,
  PLACE_USE,
  SUPPLIER_RETURN
}
