/**
 * Pharmacy (Phase 6, docs/modules/06-pharmacy.md): sells from the pharmacy shelf only, batch by
 * batch and first expiry first, to registered patients (from the doctor's prescription or not) and
 * walk-ins; returns and cancellations wait for the Admin or Owner; a daily blind count of the fast
 * movers. Stock moves through the common ledger, money through the common payments box.
 */
@ApplicationModule(
    displayName = "Pharmacy",
    allowedDependencies = {
      "platform :: audit",
      "platform :: businessdate",
      "platform :: error",
      "platform :: idempotency",
      "platform :: notifications",
      "platform :: numbers",
      "platform :: security",
      "platform :: settings",
      "patient :: patient",
      "masters :: catalog",
      "common :: stock",
      "common :: payments",
      "common :: shifts",
      "common :: orders",
      "common :: approvals"
    })
package com.nallam.hms.pharmacy;

import org.springframework.modulith.ApplicationModule;
