package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.CommonError;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import com.nallam.hms.platform.audit.AuditAction;
import com.nallam.hms.platform.audit.AuditService;
import com.nallam.hms.platform.config.DbTime;
import com.nallam.hms.platform.config.HmsProperties;
import com.nallam.hms.platform.settings.SettingsError;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The Super Admin's two-step switch (D-026) and sign-ins allowed per user (D-046). */
@Service
public class SecuritySettingsService {

  private static final Logger log = LoggerFactory.getLogger(SecuritySettingsService.class);

  public record TwoStepState(boolean available, boolean on) {}

  private final TwoStepSwitch twoStep;
  private final SessionLimit sessionLimit;
  private final UserAccountRepository users;
  private final PasswordService passwords;
  private final SignInService signIn;
  private final AuditService audit;
  private final ApplicationEventPublisher events;
  private final JdbcClient jdbc;
  private final Clock clock;
  private final ZoneId zone;

  SecuritySettingsService(
      TwoStepSwitch twoStep,
      SessionLimit sessionLimit,
      UserAccountRepository users,
      PasswordService passwords,
      SignInService signIn,
      AuditService audit,
      ApplicationEventPublisher events,
      JdbcClient jdbc,
      Clock clock,
      HmsProperties properties) {
    this.twoStep = twoStep;
    this.sessionLimit = sessionLimit;
    this.users = users;
    this.passwords = passwords;
    this.signIn = signIn;
    this.audit = audit;
    this.events = events;
    this.jdbc = jdbc;
    this.clock = clock;
    this.zone = properties.timezone();
  }

  @Transactional(readOnly = true)
  public TwoStepState twoStep(AuthenticatedUser me) {
    requireSuperAdmin(me);
    return new TwoStepState(twoStep.isAvailable(), twoStep.isSwitchedOn());
  }

  /**
   * Turns the second step on or off for Owner and Admin. The Super Admin types the current password
   * again, so an unattended or stolen session cannot weaken sign-in; a wrong one counts toward the
   * lock. Sessions already open are not touched: the change applies at the next sign-in.
   */
  @Transactional(noRollbackFor = SignInException.class)
  public TwoStepState setTwoStep(
      AuthenticatedUser me, boolean on, String currentPassword, InetAddress client) {
    requireSuperAdmin(me);
    if (!twoStep.isAvailable()) {
      throw new SignInException(SignInError.TWO_STEP_NOT_AVAILABLE);
    }
    Instant now = DbTime.millis(clock.instant());
    String ip = client.getHostAddress();
    UserAccount user =
        users.findForUpdateById(me.userId()).orElseThrow(PermissionDeniedException::new);
    if (currentPassword == null || !passwords.matches(currentPassword, user.getPasswordHash())) {
      signIn.countFailure(user, now, ip, me.workstationId(), "WRONG_CURRENT_PASSWORD");
      throw new SignInException(SignInError.PASSWORD_CURRENT_WRONG);
    }
    boolean before = twoStep.isSwitchedOn();
    if (before != on) {
      jdbc.sql(
              """
              INSERT INTO settings (setting_key, module, value, updated_at, updated_by)
              VALUES (:key, 'platform', CAST(:value AS JSON), :at, :by)
              ON DUPLICATE KEY UPDATE value = VALUES(value), updated_at = VALUES(updated_at),
                updated_by = VALUES(updated_by), version = version + 1
              """)
          .param("key", TwoStepSwitch.KEY)
          .param("value", Boolean.toString(on))
          .param("at", DbTime.toDb(now, zone))
          .param("by", me.userId())
          .update();
      twoStep.saved();
      audit.record(
          new AuditService.Entry(
              AuditAction.SETTING_CHANGED,
              "SETTING",
              TwoStepSwitch.KEY,
              me.userId(),
              Map.of("before", before, "after", on),
              ip,
              me.workstationId()));
      log.info("Two-step sign-in switched {} by userId={}", on ? "on" : "off", me.userId());
      events.publishEvent(new OwnerAlert.TwoStepSwitched(me.userId(), on));
    }
    return new TwoStepState(true, on);
  }

  @Transactional(readOnly = true)
  public SessionLimit.Stored sessionLimit(AuthenticatedUser me) {
    requireSuperAdmin(me);
    return sessionLimit.stored();
  }

  /**
   * Sets how many browsers one user may stay signed in on. Sessions already open are not touched:
   * the new number applies at each user's next sign-in.
   */
  @Transactional
  public SessionLimit.Stored setSessionLimit(
      AuthenticatedUser me, int maxSessionsPerUser, int version, InetAddress client) {
    requireSuperAdmin(me);
    if (maxSessionsPerUser < SessionLimit.MIN || maxSessionsPerUser > SessionLimit.MAX) {
      throw new BusinessRuleException(SettingsError.INVALID_VALUE, SessionLimit.KEY);
    }
    SessionLimit.Stored before = sessionLimit.storedFresh();
    if (before.version() != version) {
      throw new ConflictException(CommonError.STALE_VERSION);
    }
    if (before.maxSessionsPerUser() == maxSessionsPerUser) {
      return before;
    }
    int updated =
        jdbc.sql(
                """
                UPDATE settings SET value = CAST(:value AS JSON), version = version + 1,
                  updated_at = :at, updated_by = :by
                WHERE setting_key = :key AND version = :version
                """)
            .param("value", Integer.toString(maxSessionsPerUser))
            .param("at", DbTime.toDb(DbTime.millis(clock.instant()), zone))
            .param("by", me.userId())
            .param("key", SessionLimit.KEY)
            .param("version", version)
            .update();
    if (updated != 1) {
      throw new ConflictException(CommonError.STALE_VERSION);
    }
    sessionLimit.saved();
    audit.record(
        new AuditService.Entry(
            AuditAction.SETTING_CHANGED,
            "SETTING",
            SessionLimit.KEY,
            me.userId(),
            Map.of("before", before.maxSessionsPerUser(), "after", maxSessionsPerUser),
            client.getHostAddress(),
            me.workstationId()));
    log.info(
        "Sign-ins allowed per user changed from {} to {} by userId={}",
        before.maxSessionsPerUser(),
        maxSessionsPerUser,
        me.userId());
    return new SessionLimit.Stored(maxSessionsPerUser, version + 1);
  }

  private static void requireSuperAdmin(AuthenticatedUser me) {
    // settings.manage already belongs only to SUPER_ADMIN; this stays true if that ever changes.
    if (!SignInPolicy.SUPER_ADMIN.equals(me.roleCode())) {
      throw new PermissionDeniedException();
    }
  }
}
