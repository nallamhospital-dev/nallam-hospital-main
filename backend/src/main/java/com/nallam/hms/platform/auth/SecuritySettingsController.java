package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.auth.AuthDtos.TwoStepSwitchRequest;
import com.nallam.hms.platform.auth.AuthDtos.TwoStepSwitchResponse;
import com.nallam.hms.platform.network.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Settings → Security: the Super Admin's two-step switch (D-026), sign-ins allowed per user (D-046)
 * and the sign-in rules (D-030).
 */
@RestController
@RequestMapping("/api/v1/settings/security")
class SecuritySettingsController {

  /**
   * Set by IT at install (docs/ai/12), shown read-only to the Owner (D-030). {@code
   * sessionsPerUser} is the Owner's own setting (D-046), 0 when this environment has no limit.
   */
  record SignInRules(
      int idleMinutes,
      int absoluteHours,
      boolean singleSession,
      int sessionsPerUser,
      int lockoutAttempts,
      int lockoutBaseMinutes,
      int lockoutMaxHours,
      int passwordMinLength,
      int passwordHistory,
      boolean productionStrength) {}

  record SessionLimitRequest(
      @Min(SessionLimit.MIN) @Max(SessionLimit.MAX) int maxSessionsPerUser, int version) {}

  record SessionLimitResponse(int maxSessionsPerUser, int version) {}

  private final SecuritySettingsService settings;
  private final SessionLimit sessionLimit;
  private final SignInPolicy policy;
  private final ClientIpResolver clientIp;

  SecuritySettingsController(
      SecuritySettingsService settings,
      SessionLimit sessionLimit,
      ClientIpResolver clientIp,
      SignInPolicy policy) {
    this.settings = settings;
    this.sessionLimit = sessionLimit;
    this.policy = policy;
    this.clientIp = clientIp;
  }

  @GetMapping("/sign-in-rules")
  @PreAuthorize("hasAuthority('settings.manage')")
  SignInRules signInRules() {
    return new SignInRules(
        policy.idleMinutes(),
        policy.absoluteHours(),
        policy.singleSession(),
        sessionLimit.perUser(),
        policy.lockoutAttempts(),
        policy.lockoutBaseMinutes(),
        policy.lockoutMaxHours(),
        policy.passwordMinLength(),
        policy.passwordHistory(),
        policy.isProductionStrength());
  }

  @GetMapping("/two-step")
  @PreAuthorize("hasAuthority('settings.manage')")
  TwoStepSwitchResponse twoStep(@AuthenticationPrincipal AuthenticatedUser user) {
    SecuritySettingsService.TwoStepState state = settings.twoStep(user);
    return new TwoStepSwitchResponse(state.available(), state.on());
  }

  @PutMapping("/two-step")
  @PreAuthorize("hasAuthority('settings.manage')")
  TwoStepSwitchResponse setTwoStep(
      @AuthenticationPrincipal AuthenticatedUser user,
      @Valid @RequestBody TwoStepSwitchRequest body,
      HttpServletRequest request) {
    SecuritySettingsService.TwoStepState state =
        settings.setTwoStep(user, body.on(), body.currentPassword(), clientIp.resolve(request));
    return new TwoStepSwitchResponse(state.available(), state.on());
  }

  @GetMapping("/sessions")
  @PreAuthorize("hasAuthority('settings.manage')")
  SessionLimitResponse sessions(@AuthenticationPrincipal AuthenticatedUser user) {
    SessionLimit.Stored stored = settings.sessionLimit(user);
    return new SessionLimitResponse(stored.maxSessionsPerUser(), stored.version());
  }

  @PutMapping("/sessions")
  @PreAuthorize("hasAuthority('settings.manage')")
  SessionLimitResponse setSessions(
      @AuthenticationPrincipal AuthenticatedUser user,
      @Valid @RequestBody SessionLimitRequest body,
      HttpServletRequest request) {
    SessionLimit.Stored stored =
        settings.setSessionLimit(
            user, body.maxSessionsPerUser(), body.version(), clientIp.resolve(request));
    return new SessionLimitResponse(stored.maxSessionsPerUser(), stored.version());
  }
}
