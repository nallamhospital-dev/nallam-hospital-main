package com.nallam.hms.platform.api.notifications;

import java.util.Objects;
import java.util.Set;

/**
 * One bell message. Text must name work, never a patient: use the bill or order number, not the
 * patient's name (docs/ai/09).
 *
 * @param type what happened, e.g. GRN_POSTED; also what {@code close(type, refId)} matches
 * @param roleCodes roles whose members see it; empty when it is for {@code targetUserId} only
 * @param targetUserId one person who sees it, or null
 * @param performedBy who caused it, or null for the system
 */
public record Notice(
    String type,
    Severity severity,
    String title,
    String message,
    Set<String> roleCodes,
    Long targetUserId,
    String refType,
    String refId,
    Long performedBy) {

  public enum Severity {
    INFO,
    SUCCESS,
    WARNING,
    CRITICAL
  }

  public Notice {
    Objects.requireNonNull(type);
    Objects.requireNonNull(severity);
    Objects.requireNonNull(title);
    Objects.requireNonNull(message);
    roleCodes = roleCodes == null ? Set.of() : Set.copyOf(roleCodes);
    if (roleCodes.isEmpty() && targetUserId == null) {
      throw new IllegalArgumentException("A notice needs a role or a person to go to");
    }
  }

  public static Notice toRoles(
      String type, Severity severity, String title, String message, Set<String> roleCodes) {
    return new Notice(type, severity, title, message, roleCodes, null, null, null, null);
  }

  public Notice about(String refType, String refId) {
    return new Notice(
        type, severity, title, message, roleCodes, targetUserId, refType, refId, performedBy);
  }

  public Notice by(Long userId) {
    return new Notice(
        type, severity, title, message, roleCodes, targetUserId, refType, refId, userId);
  }
}
