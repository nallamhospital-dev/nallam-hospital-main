/**
 * Outpatient (Phase 6, docs/modules/06-op.md): the OP visit with its fee and token, the vitals and
 * doctor queues, the token display and the case sheet with prescription and advised tests. The fee
 * bill and the advised-test bill go into the common bills box; the prescription and the tests leave
 * through the common orders box, where the pharmacy and the lab pick them up.
 */
@ApplicationModule(
    displayName = "OP",
    allowedDependencies = {
      "platform :: audit",
      "platform :: businessdate",
      "platform :: error",
      "platform :: idempotency",
      "platform :: notifications",
      "platform :: security",
      "platform :: settings",
      "patient :: patient",
      "masters :: catalog",
      "common :: bills",
      "common :: lab",
      "common :: orders",
      "common :: payments"
    })
package com.nallam.hms.op;

import org.springframework.modulith.ApplicationModule;
