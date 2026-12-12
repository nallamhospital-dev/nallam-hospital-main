package com.nallam.hms;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/** The module walls of docs/ai/04. If this fails, the code is wrong, not the test. */
class ModularityTests {

  @Test
  void moduleWallsHold() {
    ApplicationModules.of(HmsApplication.class).verify();
  }
}
