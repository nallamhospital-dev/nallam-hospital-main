/**
 * Masters (layer 1, docs/modules/03-masters.md): departments, doctors, the one price list with its
 * history, wards and beds, items, suppliers and stock places. Later modules read these lists; they
 * never change them.
 */
@ApplicationModule(
    displayName = "Masters",
    allowedDependencies = {
      "platform :: audit",
      "platform :: error",
      "platform :: notifications",
      "platform :: security"
    })
package com.nallam.hms.masters;

import org.springframework.modulith.ApplicationModule;
