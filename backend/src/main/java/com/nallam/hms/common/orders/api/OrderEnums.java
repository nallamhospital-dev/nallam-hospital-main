package com.nallam.hms.common.orders.api;

import java.util.Set;

/** The order box's stored codes (ER §3, K18). New values are added at the end, never renamed. */
public final class OrderEnums {

  private OrderEnums() {}

  public enum Source {
    OP,
    IP,
    EMERGENCY,
    WALK_IN,
    OUTSIDE_RX
  }

  public enum Priority {
    ROUTINE,
    STAT,
    URGENT
  }

  public enum ItemKind {
    DRUG,
    LAB,
    SERVICE
  }

  public enum OrderStatus {
    OPEN,
    COMPLETED,
    CANCELLED
  }

  /** REQUESTED → BILLED → PAID → IN_PROGRESS → COMPLETED; cancel before the work starts. */
  public enum ItemStatus {
    REQUESTED,
    BILLED,
    PAID,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED;

    public Set<ItemStatus> allowedNext() {
      return switch (this) {
        case REQUESTED -> Set.of(BILLED, CANCELLED);
        case BILLED -> Set.of(PAID, CANCELLED);
        case PAID -> Set.of(IN_PROGRESS, COMPLETED, CANCELLED);
        case IN_PROGRESS -> Set.of(COMPLETED);
        case COMPLETED, CANCELLED -> Set.of();
      };
    }

    public boolean canMoveTo(ItemStatus next) {
      return allowedNext().contains(next);
    }

    public boolean isFinished() {
      return this == COMPLETED || this == CANCELLED;
    }
  }
}
