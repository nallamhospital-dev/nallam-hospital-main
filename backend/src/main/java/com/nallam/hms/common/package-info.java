/**
 * The common boxes (layer 2, docs/modules/04-common.md): payments, shifts, approvals, orders and
 * the stock ledger. Department modules talk to each other only through these and through events.
 * Other modules use only the named interfaces in each box's {@code api} package.
 */
@ApplicationModule(
    displayName = "Common boxes",
    allowedDependencies = {
      "platform :: audit",
      "platform :: businessdate",
      "platform :: error",
      "platform :: files",
      "platform :: idempotency",
      "platform :: notifications",
      "platform :: numbers",
      "platform :: security",
      "platform :: settings",
      "patient :: patient",
      "masters :: catalog"
    })
package com.nallam.hms.common;

import org.springframework.modulith.ApplicationModule;
