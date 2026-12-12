package com.nallam.hms.common.approvals.domain;

import java.util.Set;

/** K18: PENDING → APPROVED, REJECTED or WITHDRAWN; the last three never change again. */
public enum ApprovalStatus {
  PENDING,
  APPROVED,
  REJECTED,
  WITHDRAWN;

  public Set<ApprovalStatus> allowedNext() {
    return this == PENDING ? Set.of(APPROVED, REJECTED, WITHDRAWN) : Set.of();
  }

  public boolean canMoveTo(ApprovalStatus next) {
    return allowedNext().contains(next);
  }
}
