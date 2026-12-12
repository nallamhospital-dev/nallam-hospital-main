package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.audit.AuditAction;
import com.nallam.hms.platform.audit.AuditService;
import com.nallam.hms.platform.config.DbTime;
import com.nallam.hms.platform.config.HmsProperties;
import com.nallam.hms.platform.mfa.MfaCrypto;
import com.nallam.hms.platform.mfa.RecoveryCodes;
import com.nallam.hms.platform.mfa.Totp;
import com.nallam.hms.platform.mfa.TwoStepEnrolment;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.UiTheme;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What every signed-in user may do to their own account: password and two-step sign-in. */
@Service
public class OwnAccountService {

  private static final Logger log = LoggerFactory.getLogger(OwnAccountService.class);
  private static final String ENTITY = "USER";
  private static final String ISSUER = "Nallam HMS";

  private final UserAccountRepository users;
  private final PasswordService passwords;
  private final SignInService signIn;
  private final MfaCrypto mfaCrypto;
  private final AuditService audit;
  private final JdbcClient jdbc;
  private final Clock clock;
  private final ZoneId zone;
  private final TwoStepSwitch twoStep;

  public OwnAccountService(
      UserAccountRepository users,
      PasswordService passwords,
      SignInService signIn,
      MfaCrypto mfaCrypto,
      AuditService audit,
      JdbcClient jdbc,
      Clock clock,
      HmsProperties properties,
      TwoStepSwitch twoStep) {
    this.users = users;
    this.twoStep = twoStep;
    this.passwords = passwords;
    this.signIn = signIn;
    this.mfaCrypto = mfaCrypto;
    this.audit = audit;
    this.jdbc = jdbc;
    this.clock = clock;
    this.zone = properties.timezone();
  }

  /**
   * Current password required; a wrong one counts toward the lock like a wrong sign-in, so a
   * borrowed session cannot be used to guess it. Returns the user at their next stage.
   */
  @Transactional(noRollbackFor = SignInException.class)
  public AuthenticatedUser changePassword(
      AuthenticatedUser me, String currentPassword, String newPassword, InetAddress client) {
    Instant now = DbTime.millis(clock.instant());
    String ip = client.getHostAddress();
    UserAccount user = load(me);
    if (!passwords.meetsPolicy(newPassword, user.getUsername(), user.getFullName())) {
      throw new SignInException(SignInError.PASSWORD_POLICY, passwords.policy().describe());
    }
    if (!passwordMatches(user, currentPassword)) {
      signIn.countFailure(user, now, ip, me.workstationId(), "WRONG_CURRENT_PASSWORD");
      throw new SignInException(SignInError.PASSWORD_CURRENT_WRONG);
    }
    if (passwords.isRecentlyUsed(user.getId(), newPassword)) {
      throw new SignInException(SignInError.PASSWORD_POLICY, passwords.policy().describe());
    }
    String hash = passwords.store(user.getId(), newPassword, now);
    user.changePassword(hash, now);
    audit.record(
        new AuditService.Entry(
            AuditAction.PASSWORD_CHANGED,
            ENTITY,
            user.getId().toString(),
            user.getId(),
            Map.of(),
            ip,
            me.workstationId()));
    log.info("Password changed userId={}", user.getId());
    return me.withStage(signIn.stageOf(user));
  }

  /** A new secret for the user to scan; it is kept (encrypted) in the session until confirmed. */
  @Transactional(readOnly = true)
  public TwoStepEnrolment startTwoStep(AuthenticatedUser me) {
    if (!twoStep.isAvailable()) {
      throw new SignInException(SignInError.TWO_STEP_NOT_AVAILABLE);
    }
    UserAccount user = current(me);
    if (user.isMfaEnabled()) {
      throw new SignInException(SignInError.TWO_STEP_ALREADY_SET_UP);
    }
    byte[] secret = mfaCrypto.newTotpSecret();
    return TwoStepEnrolment.of(
        ISSUER, user.getUsername(), secret, mfaCrypto.encrypt(secret, user.getId()));
  }

  /** The user's app gave a right code: two-step is on and 10 recovery codes are issued, once. */
  public record Confirmed(AuthenticatedUser user, List<String> recoveryCodes) {}

  @Transactional(noRollbackFor = SignInException.class)
  public Confirmed confirmTwoStep(
      AuthenticatedUser me, byte[] pendingSecret, String code, InetAddress client) {
    if (pendingSecret == null) {
      throw new SignInException(SignInError.TWO_STEP_NOT_STARTED);
    }
    Instant now = DbTime.millis(clock.instant());
    String ip = client.getHostAddress();
    UserAccount user = load(me);
    if (user.isMfaEnabled()) {
      throw new SignInException(SignInError.TWO_STEP_ALREADY_SET_UP);
    }
    byte[] secret = mfaCrypto.decrypt(pendingSecret, user.getId());
    OptionalLong step = Totp.verify(secret, code, now, null);
    if (step.isEmpty()) {
      signIn.countFailure(user, now, ip, me.workstationId(), "WRONG_TWO_STEP_CODE");
      throw new SignInException(SignInError.TWO_STEP_INVALID);
    }
    user.enableMfa(mfaCrypto.encrypt(secret, user.getId()), step.getAsLong(), now);
    List<String> codes = RecoveryCodes.generate();
    jdbc.sql("DELETE FROM mfa_recovery_codes WHERE user_id = :user")
        .param("user", user.getId())
        .update();
    for (String recovery : codes) {
      jdbc.sql(
              "INSERT INTO mfa_recovery_codes (user_id, code_hash, created_at)"
                  + " VALUES (:user, :hash, :at)")
          .param("user", user.getId())
          .param("hash", mfaCrypto.recoveryCodeHash(recovery))
          .param("at", DbTime.toDb(now, zone))
          .update();
    }
    audit.record(
        new AuditService.Entry(
            AuditAction.MFA_ENROLLED,
            ENTITY,
            user.getId().toString(),
            user.getId(),
            Map.of(),
            ip,
            me.workstationId()));
    log.info("Two-step sign-in set up userId={}", user.getId());
    return new Confirmed(me.withStage(signIn.stageOf(user)), codes);
  }

  /**
   * Theme and sidebar only change how the screen looks, so they are not audited; a version clash
   * with an admin edit is retried by the browser on the next click.
   */
  @Transactional
  public void savePreferences(AuthenticatedUser me, UiTheme theme, boolean sidebarCollapsed) {
    load(me).savePreferences(theme, sidebarCollapsed);
  }

  @Transactional(readOnly = true)
  public UserAccount current(AuthenticatedUser me) {
    return users
        .findById(me.userId())
        .orElseThrow(() -> new IllegalStateException("Signed-in user has no account row"));
  }

  private boolean passwordMatches(UserAccount user, String password) {
    return passwords.matches(password, user.getPasswordHash());
  }

  // Accounts are never deleted (07), so a signed-in user's row always exists.
  private UserAccount load(AuthenticatedUser me) {
    return users
        .findForUpdateById(me.userId())
        .orElseThrow(() -> new IllegalStateException("Signed-in user has no account row"));
  }
}
