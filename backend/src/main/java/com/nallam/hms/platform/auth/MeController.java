package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.auth.AuthDtos.ChangePasswordRequest;
import com.nallam.hms.platform.auth.AuthDtos.ConfirmTwoStepRequest;
import com.nallam.hms.platform.auth.AuthDtos.MeResponse;
import com.nallam.hms.platform.auth.AuthDtos.PreferencesRequest;
import com.nallam.hms.platform.auth.AuthDtos.TwoStepConfirmedResponse;
import com.nallam.hms.platform.auth.AuthDtos.TwoStepSetupResponse;
import com.nallam.hms.platform.mfa.TwoStepEnrolment;
import com.nallam.hms.platform.network.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Own account: change password, set up two-step sign-in (01-platform §3, §8). */
@RestController
@RequestMapping("/api/v1/me")
class MeController {

  private final OwnAccountService accounts;
  private final SignInService signIn;
  private final SessionManager sessions;
  private final ClientIpResolver clientIp;
  private final MeViews me;

  MeController(
      OwnAccountService accounts,
      SignInService signIn,
      SessionManager sessions,
      ClientIpResolver clientIp,
      MeViews me) {
    this.accounts = accounts;
    this.signIn = signIn;
    this.sessions = sessions;
    this.clientIp = clientIp;
    this.me = me;
  }

  @PostMapping("/password")
  @PreAuthorize("isAuthenticated()")
  MeResponse changePassword(
      @AuthenticationPrincipal AuthenticatedUser user,
      @Valid @RequestBody ChangePasswordRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    AuthenticatedUser updated =
        accounts.changePassword(
            user, body.currentPassword(), body.newPassword(), clientIp.resolve(request));
    sessions.refresh(request, response, updated, signIn.authoritiesFor(updated));
    return me.of(updated);
  }

  @PutMapping("/preferences")
  @PreAuthorize("hasAuthority('STAGE_FULL')")
  MeResponse savePreferences(
      @AuthenticationPrincipal AuthenticatedUser user,
      @Valid @RequestBody PreferencesRequest body) {
    accounts.savePreferences(user, body.theme(), body.sidebarCollapsed());
    return me.of(user);
  }

  @PostMapping("/two-step/setup")
  @PreAuthorize("isAuthenticated()")
  TwoStepSetupResponse startTwoStep(
      @AuthenticationPrincipal AuthenticatedUser user, HttpServletRequest request) {
    TwoStepEnrolment enrolment = accounts.startTwoStep(user);
    sessions.keepTwoStepSecret(request, enrolment.encryptedSecret());
    return new TwoStepSetupResponse(enrolment.qrImage(), enrolment.manualKey());
  }

  @PostMapping("/two-step/confirm")
  @PreAuthorize("isAuthenticated()")
  TwoStepConfirmedResponse confirmTwoStep(
      @AuthenticationPrincipal AuthenticatedUser user,
      @Valid @RequestBody ConfirmTwoStepRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    OwnAccountService.Confirmed confirmed =
        accounts.confirmTwoStep(
            user, sessions.pendingTwoStepSecret(request), body.code(), clientIp.resolve(request));
    sessions.refresh(request, response, confirmed.user(), signIn.authoritiesFor(confirmed.user()));
    return new TwoStepConfirmedResponse(confirmed.recoveryCodes(), me.of(confirmed.user()));
  }
}
