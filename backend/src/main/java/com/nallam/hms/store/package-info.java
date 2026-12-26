/**
 * Central Store (Phase 5, docs/modules/05-store.md): the only door for stock into the hospital.
 * Receives supplier bills, sends stock to the pharmacy and corrects counts with approval; every
 * change of stock goes through the common stock ledger.
 */
@ApplicationModule(
    displayName = "Store",
    allowedDependencies = {
      "platform :: audit",
      "platform :: businessdate",
      "platform :: error",
      "platform :: idempotency",
      "platform :: files",
      "platform :: notifications",
      "platform :: numbers",
      "platform :: security",
      "platform :: settings",
      "masters :: catalog",
      "common :: stock",
      "common :: approvals"
    })
package com.nallam.hms.store;

import org.springframework.modulith.ApplicationModule;
