package com.nallam.hms.common.approvals.api;

import java.math.BigDecimal;
import java.util.Map;

/** One inbox for every "needs a second person" (K14 §1). */
public interface ApprovalService {

  /**
   * What is asked. {@code refLabel} is the number people see (bill or GRN number), never a
   * patient's name; {@code snapshot} is a short record of what was asked, as text.
   */
  record NewRequest(
      ApprovalType type,
      String refType,
      long refId,
      String refLabel,
      Long patientId,
      BigDecimal amount,
      BigDecimal pct,
      String reason,
      Map<String, String> snapshot) {}

  /** {@code approvedAtOnce}: the requester could decide it, so it is done in one step. */
  record Requested(long requestId, boolean approvedAtOnce) {}

  /**
   * Saves the request in the caller's transaction. Nobody approves their own request, except that a
   * requester who may decide this type completes it at once, recorded as their own approval; the
   * {@link ApprovalDecided} event then follows as for any decision.
   */
  Requested request(NewRequest request);
}
