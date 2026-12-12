package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.config.Deployment;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Production must never run with staging's easy sign-in (D-026, D-039): short passwords, no
 * common-list check, no forced change, no two-step or no network lock, nor call itself staging. If
 * a staging value leaks into production configuration, the app refuses to start instead of quietly
 * weakening sign-in. It runs while the beans are built, so the web server never opens with them.
 */
@Component
class ProductionSafetyCheck implements InitializingBean {

  private static final String LOWER_ENV = "lower-env";

  private final Environment environment;
  private final SignInPolicy policy;
  private final Deployment deployment;

  ProductionSafetyCheck(Environment environment, SignInPolicy policy, Deployment deployment) {
    this.environment = environment;
    this.policy = policy;
    this.deployment = deployment;
  }

  @Override
  public void afterPropertiesSet() {
    verify();
  }

  void verify() {
    if (!environment.acceptsProfiles(Profiles.of("prod"))) {
      return;
    }
    if (environment.acceptsProfiles(Profiles.of(LOWER_ENV))) {
      throw new IllegalStateException(
          "Production refuses the staging profile '"
              + LOWER_ENV
              + "' alongside 'prod'. See D-039.");
    }
    if (deployment.isStaging()) {
      throw new IllegalStateException(
          "Production refuses hms.deployment.environment=STAGING. See D-039.");
    }
    if (!policy.isProductionStrength()) {
      throw new IllegalStateException(
          "Production refuses relaxed sign-in settings (hms.sign-in.password-min-length >= "
              + SignInPolicy.PRODUCTION_PASSWORD_MIN_LENGTH
              + ", password-strict-checks, force-password-change, two-step-available and"
              + " network-lock-available must stay at their defaults). See D-026 and D-039.");
    }
  }
}
