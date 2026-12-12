package com.nallam.hms.common.shifts.domain;

import java.util.Set;

/**
 * K13 §2 / K18: OPEN → CLOSED → VERIFIED; OPEN → HANDOVER_PENDING → HANDED_OVER → VERIFIED;
 * HANDOVER_PENDING → OPEN when the receiver rejects the cash.
 */
public enum ShiftStatus {
  OPEN,
  HANDOVER_PENDING,
  HANDED_OVER,
  CLOSED,
  VERIFIED;

  public Set<ShiftStatus> allowedNext() {
    return switch (this) {
      case OPEN -> Set.of(CLOSED, HANDOVER_PENDING);
      case HANDOVER_PENDING -> Set.of(HANDED_OVER, OPEN);
      case HANDED_OVER, CLOSED -> Set.of(VERIFIED);
      case VERIFIED -> Set.of();
    };
  }

  public boolean canMoveTo(ShiftStatus next) {
    return allowedNext().contains(next);
  }

  /** The person still holds this drawer: one such shift per person at a time. */
  public boolean isRunning() {
    return this == OPEN || this == HANDOVER_PENDING;
  }
}
