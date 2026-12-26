/**
 * Patient (layer 1, docs/modules/02-patient.md): registration, search, profile and patient card.
 * Every visit, bill and test hangs off a patient registered here.
 */
@ApplicationModule(
    displayName = "Patient",
    allowedDependencies = {
      "platform :: audit",
      "platform :: businessdate",
      "platform :: error",
      "platform :: idempotency",
      "platform :: numbers",
      "platform :: security",
      "platform :: settings"
    })
package com.nallam.hms.patient;

import org.springframework.modulith.ApplicationModule;
