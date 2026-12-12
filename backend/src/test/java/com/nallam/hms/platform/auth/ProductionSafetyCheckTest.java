package com.nallam.hms.platform.auth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.platform.config.Deployment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;

/** D-026, D-039: staging's easy sign-in can never run in production. */
class ProductionSafetyCheckTest {

  private static final Deployment PRODUCTION = new Deployment(Deployment.Environment.PRODUCTION);
  private static final Deployment STAGING = new Deployment(Deployment.Environment.STAGING);

  private static SignInPolicy policy(
      int minLength, boolean strict, boolean forceChange, boolean twoStep, boolean networkLock) {
    return new SignInPolicy(
        30, 12, true, 5, 15, 24, minLength, 5, strict, forceChange, twoStep, networkLock);
  }

  private static SignInPolicy strong() {
    return policy(12, true, true, true, true);
  }

  private static MockEnvironment profiles(String... names) {
    MockEnvironment environment = new MockEnvironment();
    environment.setActiveProfiles(names);
    return environment;
  }

  @Test
  void productionStartsWithProductionValues() {
    assertThatCode(() -> new ProductionSafetyCheck(profiles("prod"), strong(), PRODUCTION).verify())
        .doesNotThrowAnyException();
  }

  @ParameterizedTest
  @CsvSource({
    "4, true, true, true, true",
    "12, false, true, true, true",
    "12, true, false, true, true",
    "12, true, true, false, true",
    "12, true, true, true, false",
  })
  void productionRefusesAnyStagingValue(
      int minLength, boolean strict, boolean forceChange, boolean twoStep, boolean networkLock) {
    ProductionSafetyCheck check =
        new ProductionSafetyCheck(
            profiles("prod"),
            policy(minLength, strict, forceChange, twoStep, networkLock),
            PRODUCTION);
    assertThatThrownBy(check::verify)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("D-039");
  }

  @Test
  void productionRefusesToCallItselfStaging() {
    assertThatThrownBy(
            () -> new ProductionSafetyCheck(profiles("prod"), strong(), STAGING).verify())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("hms.deployment.environment");
  }

  @Test
  void productionRefusesTheStagingProfileAlongsideIt() {
    assertThatThrownBy(
            () ->
                new ProductionSafetyCheck(profiles("prod", "lower-env"), strong(), PRODUCTION)
                    .verify())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("lower-env");
  }

  @Test
  void stagingMayRelax() {
    assertThatCode(
            () ->
                new ProductionSafetyCheck(
                        profiles("staging", "lower-env"),
                        policy(4, false, false, false, false),
                        STAGING)
                    .verify())
        .doesNotThrowAnyException();
  }
}
