package com.nallam.hms.platform.api.audit;

import java.util.Map;

/**
 * Writes one hash-chained audit entry in the caller's transaction; who, from which address and
 * which workstation come from the signed-in request. Details hold ids and field names, never
 * patient data, passwords or tokens (docs/ai/09).
 */
public interface AuditTrail {

  /**
   * @param action upper-case code such as {@code PATIENT_REGISTERED}, owned by the calling module
   */
  void record(String action, String entity, String entityId, Map<String, ?> details);
}
