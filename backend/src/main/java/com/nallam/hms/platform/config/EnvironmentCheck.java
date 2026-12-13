package com.nallam.hms.platform.config;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Exactly one environment runs at a time (D-049): SPRING_PROFILES_ACTIVE must be dev, stage or
 * prod. Without one, the database and security settings of no environment apply, so the app refuses
 * to start with a message that says what to set. Automated tests use the test profile.
 */
@Component
class EnvironmentCheck implements InitializingBean {

  static final Set<String> ENVIRONMENTS = Set.of("dev", "stage", "prod");

  private final Environment environment;

  EnvironmentCheck(Environment environment) {
    this.environment = environment;
  }

  @Override
  public void afterPropertiesSet() {
    verify(Arrays.asList(environment.getActiveProfiles()));
  }

  static void verify(List<String> active) {
    if (active.contains("test")) {
      return;
    }
    List<String> chosen = active.stream().filter(ENVIRONMENTS::contains).distinct().toList();
    if (chosen.size() != 1) {
      throw new IllegalStateException(
          "Set SPRING_PROFILES_ACTIVE to exactly one of dev, stage or prod (now: "
              + (active.isEmpty() ? "nothing" : String.join(", ", active))
              + "). See D-049.");
    }
  }
}
