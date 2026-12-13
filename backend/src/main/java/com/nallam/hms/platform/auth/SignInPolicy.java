package com.nallam.hms.platform.auth;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Sign-in and session limits (01-platform §16, D-022, D-024, D-026, D-039). Defaults are the
 * production values. Staging relaxes the password rules and turns two-step sign-in and the network
 * lock off (application-dev.properties, application-stage.properties); {@link
 * ProductionSafetyCheck} refuses to start production with any of those relaxations. Whether
 * two-step is asked in production is the Super Admin's switch ({@link TwoStepSwitch}).
 */
@Validated
@ConfigurationProperties("hms.sign-in")
public record SignInPolicy(
    @DefaultValue("30") @Min(5) @Max(480) int idleMinutes,
    @DefaultValue("12") @Min(1) @Max(24) int absoluteHours,
    @DefaultValue("true") boolean singleSession,
    @DefaultValue("5") @Min(3) @Max(10) int lockoutAttempts,
    @DefaultValue("15") @Min(5) int lockoutBaseMinutes,
    @DefaultValue("24") @Min(1) @Max(72) int lockoutMaxHours,
    @DefaultValue("12") @Min(4) @Max(64) int passwordMinLength,
    @DefaultValue("5") @Min(1) @Max(24) int passwordHistory,
    /* Common-password list, name check and reuse history. Off only on staging. */
    @DefaultValue("true") boolean passwordStrictChecks,
    /* New accounts must replace the password they were given. Off only on staging. */
    @DefaultValue("true") boolean forcePasswordChange,
    /* Two-step sign-in exists in this environment at all. Off only on staging. */
    @DefaultValue("true") boolean twoStepAvailable,
    /* The allowed-networks list is enforced at sign-in. Off only on staging. */
    @DefaultValue("true") boolean networkLockAvailable) {

  /** The production floor; staging may go lower (D-026). */
  public static final int PRODUCTION_PASSWORD_MIN_LENGTH = 12;

  public static final String SUPER_ADMIN = "SUPER_ADMIN";
  public static final int PASSWORD_MAX_LENGTH = 128;

  public Duration idleTimeout() {
    return Duration.ofMinutes(idleMinutes);
  }

  public Duration absoluteTimeout() {
    return Duration.ofHours(absoluteHours);
  }

  /** True when every rule is at its production value. */
  public boolean isProductionStrength() {
    return passwordMinLength >= PRODUCTION_PASSWORD_MIN_LENGTH
        && passwordStrictChecks
        && forcePasswordChange
        && twoStepAvailable
        && networkLockAvailable;
  }

  /** Owner may sign in from any network and any computer when the setting allows it (P-8). */
  public static boolean isExemptFromPlaceChecks(String roleCode, boolean ownerAnywhere) {
    return ownerAnywhere && SUPER_ADMIN.equals(roleCode);
  }
}
