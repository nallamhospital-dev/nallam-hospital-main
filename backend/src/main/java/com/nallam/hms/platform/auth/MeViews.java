package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.auth.AuthDtos.MeResponse;
import com.nallam.hms.platform.auth.AuthDtos.PasswordRules;
import com.nallam.hms.platform.auth.AuthDtos.Preferences;
import com.nallam.hms.platform.auth.AuthDtos.PreviousSignIn;
import com.nallam.hms.platform.auth.AuthDtos.RoleView;
import com.nallam.hms.platform.config.Deployment;
import com.nallam.hms.platform.user.PasswordPolicy;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.UserAccount;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.stereotype.Component;

/** Builds the "who am I" answer the app loads on every start. */
@Component
class MeViews {

  private final OwnAccountService accounts;
  private final SignInService signIn;
  private final SignInPolicy policy;
  private final Clock clock;
  private final BusinessDateService businessDate;
  private final PasswordPolicy passwordPolicy;
  private final Deployment deployment;

  MeViews(
      OwnAccountService accounts,
      SignInService signIn,
      SignInPolicy policy,
      Clock clock,
      PasswordService passwords,
      BusinessDateService businessDate,
      Deployment deployment) {
    this.deployment = deployment;
    this.passwordPolicy = passwords.policy();
    this.accounts = accounts;
    this.signIn = signIn;
    this.policy = policy;
    this.clock = clock;
    this.businessDate = businessDate;
  }

  MeResponse of(AuthenticatedUser me) {
    UserAccount account = accounts.current(me);
    List<String> permissions =
        signIn.authoritiesFor(me).stream()
            .filter(a -> !SignInService.FULL_SESSION_AUTHORITY.equals(a))
            .toList();
    PreviousSignIn previous =
        me.previousSignInAt() == null
            ? null
            : new PreviousSignIn(
                me.previousSignInAt().atZone(clock.getZone()).toOffsetDateTime(),
                me.previousSignInIp());
    OffsetDateTime now = OffsetDateTime.now(clock);
    return new MeResponse(
        me.userId(),
        me.username(),
        me.fullName(),
        account.getDesignation(),
        new RoleView(me.roleCode(), me.roleName()),
        me.stage(),
        account.isMfaEnabled(),
        policy.twoStepAvailable(),
        permissions,
        previous,
        businessDate.today(),
        now,
        policy.idleMinutes(),
        new PasswordRules(passwordPolicy.minLength(), passwordPolicy.describe()),
        new Preferences(account.getUiTheme(), account.isUiSidebarCollapsed()),
        deployment.environment());
  }
}
