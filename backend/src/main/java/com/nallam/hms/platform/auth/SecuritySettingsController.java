package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.auth.AuthDtos.TwoStepSwitchRequest;
import com.nallam.hms.platform.auth.AuthDtos.TwoStepSwitchResponse;
import com.nallam.hms.platform.network.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Settings → Security: the Super Admin's two-step switch (D-026) and the sign-in rules (D-030). */
@RestController
@RequestMapping("/api/v1/settings/security")
class SecuritySettingsController {

  /** Set by IT at install (docs/ai/12), shown read-only to the Owner (D-030). */
  record SignInRules(
      int idleMinutes,
      int absoluteHours,
      boolean singleSession,
      int lockoutAttempts,
      int lockoutBaseMinutes,
      int lockoutMaxHours,
      int passwordMinLength,
      int passwordHistory,
      boolean productionStrength) {}

  private final SecuritySettingsService settings;
  private final SignInPolicy policy;
  private final ClientIpResolver clientIp;

  SecuritySettingsController(
      SecuritySettingsService settings, ClientIpResolver clientIp, SignInPolicy policy) {
    this.settings = settings;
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
}
