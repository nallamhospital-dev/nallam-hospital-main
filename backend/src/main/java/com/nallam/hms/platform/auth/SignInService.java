package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.api.error.CommonError;
import com.nallam.hms.platform.api.error.ErrorCode;
import com.nallam.hms.platform.api.event.UserSignedIn;
import com.nallam.hms.platform.api.event.UserSignedOut;
import com.nallam.hms.platform.audit.AuditAction;
import com.nallam.hms.platform.audit.AuditService;
import com.nallam.hms.platform.config.DbTime;
import com.nallam.hms.platform.config.HmsProperties;
import com.nallam.hms.platform.mfa.MfaCrypto;
import com.nallam.hms.platform.mfa.Totp;
import com.nallam.hms.platform.network.Cidr;
import com.nallam.hms.platform.network.IpAddresses;
import com.nallam.hms.platform.network.PlaceChecks;
import com.nallam.hms.platform.network.PlaceChecks.WorkstationResult;
import com.nallam.hms.platform.settings.SettingKey;
import com.nallam.hms.platform.settings.SettingsService;
import com.nallam.hms.platform.user.Lockout;
import com.nallam.hms.platform.user.PasswordHasher;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import com.nallam.hms.platform.user.UserStatus;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sign-in steps of 01-platform §4.1, in order. Failures are returned, not thrown, so the
 * failed-attempt counter and the LOGIN_FAILED audit row commit even though the sign-in fails.
 */
@Service
public class SignInService {

  private static final Logger log = LoggerFactory.getLogger(SignInService.class);

  /** Authority every FULL session carries; /auth and /me are the only paths open without it. */
  public static final String FULL_SESSION_AUTHORITY = "STAGE_FULL";

  static final Duration TWO_STEP_WINDOW = Duration.ofMinutes(5);
  private static final Pattern USERNAME = Pattern.compile("^[a-z][a-z0-9._]{2,19}$");
  private static final DateTimeFormatter LOCK_TIME =
      DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH);
  private static final String ENTITY = "USER";

  /** Outcome of a sign-in step. */
  public sealed interface Result {
    record Failed(ErrorCode error, Object... args) implements Result {}

    record TwoStepDue(PendingTwoStep pending) implements Result {}

    record SignedIn(AuthenticatedUser user, List<String> authorities) implements Result {}
  }

  private final UserAccountRepository users;
  private final RoleRepository roles;
  private final PasswordHasher hasher;
  private final PlaceChecks places;
  private final MfaCrypto mfaCrypto;
  private final AuditService audit;
  private final ApplicationEventPublisher events;
  private final JdbcClient jdbc;
  private final SignInPolicy policy;
  private final Clock clock;
  private final ZoneId zone;
  private final Lockout lockout;
  private final SettingsService settings;
  private final TwoStepSwitch twoStep;

  public SignInService(
      UserAccountRepository users,
      RoleRepository roles,
      PasswordHasher hasher,
      PlaceChecks places,
      MfaCrypto mfaCrypto,
      AuditService audit,
      ApplicationEventPublisher events,
      JdbcClient jdbc,
      SignInPolicy policy,
      Clock clock,
      HmsProperties properties,
      TwoStepSwitch twoStep,
      SettingsService settings) {
    this.settings = settings;
    this.users = users;
    this.roles = roles;
    this.hasher = hasher;
    this.places = places;
    this.mfaCrypto = mfaCrypto;
    this.audit = audit;
    this.events = events;
    this.jdbc = jdbc;
    this.policy = policy;
    this.clock = clock;
    this.zone = properties.timezone();
    this.twoStep = twoStep;
    this.lockout =
        new Lockout(
            policy.lockoutAttempts(),
            Duration.ofMinutes(policy.lockoutBaseMinutes()),
            Duration.ofHours(policy.lockoutMaxHours()));
  }

  /** Steps 2–9: who, password, network, workstation, then two-step or signed in. */
  @Transactional
  public Result passwordStep(
      String typedUsername, String password, InetAddress client, String deviceSecret) {
    Instant now = now();
    String ip = client.getHostAddress();
    String username = typedUsername == null ? "" : typedUsername.trim().toLowerCase(Locale.ROOT);

    UserAccount user =
        USERNAME.matcher(username).matches()
            ? users.findForUpdateByUsername(username).orElse(null)
            : null;
    if (user == null) {
      hasher.burnEqualTime(password);
      failedAudit(null, ip, null, "UNKNOWN_USER");
      return new Result.Failed(SignInError.BAD_CREDENTIALS);
    }
    if (user.getStatus() == UserStatus.DISABLED) {
      hasher.burnEqualTime(password);
      failedAudit(user.getId(), ip, null, "DISABLED");
      return new Result.Failed(SignInError.BAD_CREDENTIALS);
    }
    if (user.isLockedAt(now)) {
      failedAudit(user.getId(), ip, null, "LOCKED");
      return lockedResult(user.getLockedUntil());
    }
    if (!hasher.matches(password, user.getPasswordHash())) {
      countFailure(user, now, ip, null, "WRONG_PASSWORD");
      return new Result.Failed(SignInError.BAD_CREDENTIALS);
    }

    String role = user.getRole().getCode();
    // The Owner's switches on Settings → Hospital Network Access (K15 §1).
    boolean exempt =
        SignInPolicy.isExemptFromPlaceChecks(
            role, settings.flag(SettingKey.NETWORK_OWNER_ANYWHERE));
    if (policy.networkLockAvailable()
        && settings.flag(SettingKey.NETWORK_RESTRICT_STAFF)
        && !exempt
        && !places.isAllowedNetwork(client)) {
      failedAudit(user.getId(), ip, null, "NETWORK_NOT_ALLOWED");
      return new Result.Failed(SignInError.NETWORK_NOT_ALLOWED);
    }
    WorkstationResult workstation =
        places.checkWorkstation(
            user.getRole().getId(),
            deviceSecret,
            settings.flag(SettingKey.WORKSTATIONS_ENFORCE) && !exempt);
    if (workstation instanceof WorkstationResult.Denied) {
      failedAudit(user.getId(), ip, null, "WORKSTATION_NOT_ALLOWED");
      return new Result.Failed(SignInError.WORKSTATION_NOT_ALLOWED);
    }
    Long workstationId = ((WorkstationResult.Allowed) workstation).workstationId();

    if (twoStep.requiredFor(user.getRole()) && user.isMfaEnabled()) {
      return new Result.TwoStepDue(new PendingTwoStep(user.getId(), workstationId, now));
    }
    return completeSignIn(user, now, ip, workstationId);
  }

  /** Step 8 for an enrolled user: a TOTP code, or one unused recovery code. */
  @Transactional
  public Result twoStep(
      PendingTwoStep pending, String code, String recoveryCode, InetAddress client) {
    Instant now = now();
    String ip = client.getHostAddress();
    UserAccount user = users.findForUpdateById(pending.userId()).orElse(null);
    if (user == null
        || user.getStatus() == UserStatus.DISABLED
        || pending.passwordOkAt().plus(TWO_STEP_WINDOW).isBefore(now)) {
      return new Result.Failed(CommonError.NOT_SIGNED_IN);
    }
    if (user.isLockedAt(now)) {
      failedAudit(user.getId(), ip, pending.workstationId(), "LOCKED");
      return lockedResult(user.getLockedUntil());
    }
    if (recoveryCode != null && !recoveryCode.isBlank()) {
      int used =
          jdbc.sql(
                  "UPDATE mfa_recovery_codes SET used_at = :at"
                      + " WHERE user_id = :user AND code_hash = :hash AND used_at IS NULL")
              .param("at", DbTime.toDb(now, zone))
              .param("user", user.getId())
              .param("hash", mfaCrypto.recoveryCodeHash(recoveryCode))
              .update();
      if (used != 1) {
        countFailure(user, now, ip, pending.workstationId(), "WRONG_RECOVERY_CODE");
        return new Result.Failed(SignInError.TWO_STEP_INVALID);
      }
      audit.record(
          new AuditService.Entry(
              AuditAction.RECOVERY_CODE_USED,
              ENTITY,
              user.getId().toString(),
              user.getId(),
              Map.of("remaining", remainingRecoveryCodes(user.getId())),
              ip,
              pending.workstationId()));
      return completeSignIn(user, now, ip, pending.workstationId());
    }
    byte[] secret = mfaCrypto.decrypt(user.getMfaSecretEnc(), user.getId());
    OptionalLong step = Totp.verify(secret, code, now, user.getMfaLastStep());
    if (step.isEmpty()) {
      countFailure(user, now, ip, pending.workstationId(), "WRONG_TWO_STEP_CODE");
      return new Result.Failed(SignInError.TWO_STEP_INVALID);
    }
    user.markTotpStepUsed(step.getAsLong());
    return completeSignIn(user, now, ip, pending.workstationId());
  }

  @Transactional
  public void signOut(AuthenticatedUser user, InetAddress client) {
    audit.record(
        new AuditService.Entry(
            AuditAction.USER_SIGNED_OUT,
            ENTITY,
            Long.toString(user.userId()),
            user.userId(),
            Map.of(),
            client.getHostAddress(),
            user.workstationId()));
    log.info("User signed out userId={}", user.userId());
    events.publishEvent(new UserSignedOut(user.userId(), now()));
  }

  /** The permissions a session carries at its stage: none until the forced steps are done. */
  public List<String> authoritiesFor(AuthenticatedUser user) {
    if (user.stage() != SignInStage.FULL) {
      return List.of();
    }
    List<String> authorities = new ArrayList<>(roles.permissionCodes(user.roleId()));
    authorities.add(FULL_SESSION_AUTHORITY);
    return List.copyOf(authorities);
  }

  SignInStage stageOf(UserAccount user) {
    if (user.isMustChangePassword()) {
      return SignInStage.MUST_CHANGE_PASSWORD;
    }
    if (twoStep.requiredFor(user.getRole()) && !user.isMfaEnabled()) {
      return SignInStage.MUST_SET_UP_TWO_STEP;
    }
    return SignInStage.FULL;
  }

  /** Counts a wrong password or code toward the lock (P-3) and audits it. */
  void countFailure(UserAccount user, Instant now, String ip, Long workstationId, String reason) {
    Instant lockedUntil = user.recordFailedAttempt(lockout, now);
    failedAudit(user.getId(), ip, workstationId, reason);
    if (lockedUntil != null) {
      log.warn(
          "Account locked after repeated failures userId={} until={}", user.getId(), lockedUntil);
      Map<String, Object> details = new HashMap<>();
      details.put("until", lockedUntil.toString());
      details.put("lockNumber", user.getLockCount());
      audit.record(
          new AuditService.Entry(
              AuditAction.ACCOUNT_LOCKED,
              ENTITY,
              user.getId().toString(),
              user.getId(),
              details,
              ip,
              workstationId));
      events.publishEvent(new OwnerAlert.AccountLocked(user.getId(), lockedUntil));
    }
  }

  private Result completeSignIn(UserAccount user, Instant now, String ip, Long workstationId) {
    Instant previousAt = user.getLastLoginAt();
    String previousIp = user.getLastLoginIp();
    user.recordSignIn(now, ip);
    String role = user.getRole().getCode();
    if (user.getRole().isNeedsTwoStep()) {
      noteSignInNetwork(user, ip, now);
    }
    audit.record(
        new AuditService.Entry(
            AuditAction.USER_SIGNED_IN,
            ENTITY,
            user.getId().toString(),
            user.getId(),
            Map.of(),
            ip,
            workstationId));
    log.info("User signed in userId={}", user.getId());
    events.publishEvent(new UserSignedIn(user.getId(), role, workstationId, now));
    AuthenticatedUser principal =
        new AuthenticatedUser(
            user.getId(),
            user.getUsername(),
            user.getFullName(),
            user.getRole().getId(),
            role,
            user.getRole().getName(),
            stageOf(user),
            workstationId,
            ip,
            now,
            previousAt,
            previousIp);
    return new Result.SignedIn(principal, authoritiesFor(principal));
  }

  private void noteSignInNetwork(UserAccount user, String ip, Instant now) {
    String network = IpAddresses.parse(ip).map(Cidr::networkOf).orElse(ip);
    int added =
        jdbc.sql(
                "INSERT IGNORE INTO known_sign_in_networks (user_id, network_prefix, first_seen_at)"
                    + " VALUES (:user, :network, :at)")
            .param("user", user.getId())
            .param("network", network)
            .param("at", DbTime.toDb(now, zone))
            .update();
    if (added == 1) {
      log.info("Owner/Admin signed in from a new network userId={}", user.getId());
      events.publishEvent(
          new OwnerAlert.PrivilegedSignInFromNewNetwork(
              user.getId(), user.getRole().getCode(), network));
    }
  }

  private int remainingRecoveryCodes(long userId) {
    return jdbc.sql(
            "SELECT COUNT(*) FROM mfa_recovery_codes WHERE user_id = :user AND used_at IS NULL")
        .param("user", userId)
        .query(Integer.class)
        .single();
  }

  private Result lockedResult(Instant lockedUntil) {
    return new Result.Failed(
        SignInError.ACCOUNT_LOCKED, LOCK_TIME.format(lockedUntil.atZone(zone)));
  }

  /** One WARN per refused sign-in so repeated tries show up in monitoring (docs/ai/09). */
  private void failedAudit(Long userId, String ip, Long workstationId, String reason) {
    log.warn("Sign-in refused reason={} userId={} ip={}", reason, userId, ip);
    audit.record(
        new AuditService.Entry(
            AuditAction.LOGIN_FAILED,
            ENTITY,
            userId == null ? null : userId.toString(),
            userId,
            Map.of("reason", reason),
            ip,
            workstationId));
  }

  private Instant now() {
    return DbTime.millis(clock.instant());
  }
}
