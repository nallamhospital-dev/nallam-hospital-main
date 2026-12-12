package com.nallam.hms.common.approvals.api;

/**
 * A request was approved or rejected. The module that raised it listens and filters on {@code
 * type}; listeners must be idempotent (check {@code requestId} before acting).
 */
public record ApprovalDecided(
    long requestId,
    ApprovalType type,
    String refType,
    long refId,
    boolean approved,
    long decidedBy,
    String note) {}
