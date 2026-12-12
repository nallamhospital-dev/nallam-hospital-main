package com.nallam.hms.common.shifts.api;

import java.util.Optional;

/** The cash drawer every payment is counted in (K13). */
public interface ShiftService {

  /** The caller's running shift. */
  record OpenShift(long id, String shiftNo, Counter counter) {}

  /**
   * The caller's open shift, to stamp on a payment. Fails with NO_OPEN_SHIFT when there is none,
   * except for a user who may work outside shifts (Super Admin, {@code shift.report}): then empty,
   * and the payment shows in "Payments outside any shift".
   */
  Optional<OpenShift> requireOpenShift();
}
