package com.nallam.hms.platform.access;

import com.nallam.hms.platform.access.AccessDtos.CreateUserRequest;
import com.nallam.hms.platform.access.AccessDtos.UpdateUserRequest;
import com.nallam.hms.platform.access.AccessDtos.UserView;
import com.nallam.hms.platform.access.AccessDtos.UsersOverview;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.CommonError;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import com.nallam.hms.platform.api.files.FileStore;
import com.nallam.hms.platform.api.files.FileType;
import com.nallam.hms.platform.api.files.StoredFile;
import com.nallam.hms.platform.audit.AuditAction;
import com.nallam.hms.platform.audit.AuditService;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.auth.SessionManager;
import com.nallam.hms.platform.config.DbTime;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.Role;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import com.nallam.hms.platform.user.UserStatus;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User Accounts (01-platform §4.4, §19). Every write first takes a row lock on the Super Admin
 * role, so two administrators working at once cannot both pass the licence or last-Super-Admin
 * check and break it together.
 */
@Service
public class UserAdminService {

  private static final String ENTITY = "USER";
  private static final String SIGNATURE_CATEGORY = "USER_SIGNATURE";
  private static final String MAX_ACCOUNTS_KEY = "users.maxAccounts";
  private static final int DEFAULT_MAX_ACCOUNTS = 10;
  private static final Logger log = LoggerFactory.getLogger(UserAdminService.class);

  private final UserAccountRepository users;
  private final RoleRepository roles;
  private final RoleAdminService roleAdmin;
  private final PasswordService passwords;
  private final SessionManager sessions;
  private final AuditService audit;
  private final JdbcClient jdbc;
  private final Clock clock;
  private final FileStore files;

  UserAdminService(
      UserAccountRepository users,
      RoleRepository roles,
      RoleAdminService roleAdmin,
      PasswordService passwords,
      SessionManager sessions,
      AuditService audit,
      JdbcClient jdbc,
      Clock clock,
      FileStore files) {
    this.users = users;
    this.roles = roles;
    this.roleAdmin = roleAdmin;
    this.passwords = passwords;
    this.sessions = sessions;
    this.audit = audit;
    this.jdbc = jdbc;
    this.clock = clock;
    this.files = files;
  }

  @Transactional(readOnly = true)
  public UsersOverview overview() {
    Instant now = clock.instant();
    List<UserView> all =
        users.findAll().stream()
            .sorted(
                Comparator.comparing((UserAccount u) -> u.getStatus() == UserStatus.DISABLED)
                    .thenComparing(UserAccount::getFullName, String.CASE_INSENSITIVE_ORDER))
            .map(u -> view(u, now))
            .toList();
    return new UsersOverview(all, maxAccounts(), activeCount());
  }

  @Transactional
  public UserView create(AuthenticatedUser me, CreateUserRequest request, InetAddress client) {
    lockAccountRules();
    Role role = assignable(me, request.roleId());
    String username = request.username().strip().toLowerCase(java.util.Locale.ROOT);
    if (users.findByUsername(username).isPresent()) {
      throw new ConflictException(AccessError.USERNAME_TAKEN);
    }
    requireSignatoryDetails(request.signatory(), request.qualification(), request.councilRegNo());
    requireLicenceRoom();
    requireGoodPassword(request.temporaryPassword(), username, request.fullName());

    Instant now = DbTime.millis(clock.instant());
    // A placeholder hash until the row has an id; the real one goes through the history table.
    UserAccount user = UserAccount.create(username, request.fullName().strip(), role, "-", now);
    user.updateDetails(
        request.fullName().strip(),
        blankToNull(request.phone()),
        blankToNull(request.designation()),
        blankToNull(request.qualification()),
        blankToNull(request.councilRegNo()),
        request.signatory());
    users.saveAndFlush(user);
    user.changePassword(passwords.store(user.getId(), request.temporaryPassword(), now), now);
    user.requirePasswordChange();
    users.flush();

    Map<String, Object> details = new HashMap<>();
    details.put("username", username);
    details.put("role", role.getName());
    details.put("signatory", request.signatory());
    record(me, AuditAction.USER_CREATED, user, details, client);
    log.info(
        "User created userId={} roleId={} by userId={}", user.getId(), role.getId(), me.userId());
    return view(user, now);
  }

  @Transactional
  public UserView update(
      AuthenticatedUser me, long id, UpdateUserRequest request, InetAddress client) {
    lockAccountRules();
    UserAccount user = manageable(me, id);
    if (request.version() != user.getVersion()) {
      throw new ConflictException(CommonError.STALE_VERSION);
    }
    requireSignatoryDetails(request.signatory(), request.qualification(), request.councilRegNo());
    Role before = user.getRole();
    boolean roleChanges = !before.getId().equals(request.roleId());
    if (roleChanges) {
      if (user.getId() == me.userId()) {
        throw new BusinessRuleException(AccessError.OWN_ROLE_CHANGE);
      }
      Role after = assignable(me, request.roleId());
      if (before.isLocked() && user.getStatus() != UserStatus.DISABLED) {
        requireAnotherActiveSuperAdmin(user);
      }
      user.changeRole(after);
    }
    boolean signatoryBefore = user.isSignatory();
    user.updateDetails(
        request.fullName().strip(),
        blankToNull(request.phone()),
        blankToNull(request.designation()),
        blankToNull(request.qualification()),
        blankToNull(request.councilRegNo()),
        request.signatory());
    users.flush();

    record(me, AuditAction.USER_UPDATED, user, Map.of("username", user.getUsername()), client);
    if (roleChanges) {
      record(
          me,
          AuditAction.ROLE_CHANGED,
          user,
          Map.of("before", before.getName(), "after", user.getRole().getName()),
          client);
      // New access starts with a fresh sign-in, never mid-shift on an old screen.
      sessions.endAllSessions(user.getId());
    }
    if (signatoryBefore != user.isSignatory()) {
      record(
          me,
          AuditAction.SIGNATORY_CHANGED,
          user,
          Map.of("before", signatoryBefore, "after", user.isSignatory()),
          client);
    }
    log.info("User updated userId={} roleChanged={} by userId={}", id, roleChanges, me.userId());
    return view(user, clock.instant());
  }

  @Transactional
  public UserView disable(AuthenticatedUser me, long id, InetAddress client) {
    lockAccountRules();
    UserAccount user = manageableOther(me, id);
    if (user.getStatus() == UserStatus.DISABLED) {
      return view(user, clock.instant());
    }
    if (user.getRole().isLocked()) {
      requireAnotherActiveSuperAdmin(user);
    }
    user.disable();
    users.flush();
    sessions.endAllSessions(user.getId());
    record(me, AuditAction.USER_DISABLED, user, Map.of(), client);
    log.info("User disabled userId={} by userId={}", id, me.userId());
    return view(user, clock.instant());
  }

  @Transactional
  public UserView enable(AuthenticatedUser me, long id, InetAddress client) {
    lockAccountRules();
    UserAccount user = manageableOther(me, id);
    if (user.getStatus() != UserStatus.DISABLED) {
      return view(user, clock.instant());
    }
    if (!user.getRole().isActive()) {
      throw new BusinessRuleException(AccessError.ROLE_NOT_ACTIVE);
    }
    requireLicenceRoom();
    user.enable();
    users.flush();
    record(me, AuditAction.USER_ENABLED, user, Map.of(), client);
    log.info("User enabled userId={} by userId={}", id, me.userId());
    return view(user, clock.instant());
  }

  @Transactional
  public UserView resetPassword(
      AuthenticatedUser me, long id, String temporaryPassword, InetAddress client) {
    UserAccount user = manageableOther(me, id);
    requireGoodPassword(temporaryPassword, user.getUsername(), user.getFullName());
    Instant now = DbTime.millis(clock.instant());
    user.changePassword(passwords.store(user.getId(), temporaryPassword, now), now);
    user.requirePasswordChange();
    user.unlock();
    users.flush();
    sessions.endAllSessions(user.getId());
    record(me, AuditAction.PASSWORD_RESET, user, Map.of(), client);
    log.info("Password reset userId={} by userId={}", id, me.userId());
    return view(user, now);
  }

  @Transactional
  public UserView unlock(AuthenticatedUser me, long id, InetAddress client) {
    UserAccount user = manageableOther(me, id);
    Instant now = clock.instant();
    if (!user.isLockedAt(now)) {
      throw new BusinessRuleException(AccessError.NOT_LOCKED);
    }
    user.unlock();
    users.flush();
    record(me, AuditAction.ACCOUNT_UNLOCKED, user, Map.of(), client);
    log.info("Account unlocked userId={} by userId={}", id, me.userId());
    return view(user, now);
  }

  @Transactional
  public UserView resetTwoStep(AuthenticatedUser me, long id, InetAddress client) {
    UserAccount user = manageableOther(me, id);
    if (!user.isMfaEnabled()) {
      throw new BusinessRuleException(AccessError.NO_TWO_STEP);
    }
    user.resetTwoStep();
    users.flush();
    jdbc.sql("DELETE FROM mfa_recovery_codes WHERE user_id = :user")
        .param("user", user.getId())
        .update();
    sessions.endAllSessions(user.getId());
    record(me, AuditAction.MFA_RESET, user, Map.of(), client);
    log.info("Two-step reset userId={} by userId={}", id, me.userId());
    return view(user, clock.instant());
  }

  @Transactional
  public int endSessions(AuthenticatedUser me, long id, InetAddress client) {
    UserAccount user = manageableOther(me, id);
    int ended = sessions.endAllSessions(user.getId());
    record(me, AuditAction.SESSIONS_ENDED, user, Map.of("count", ended), client);
    return ended;
  }

  /** The signature printed on reports this person signs: PNG or JPG only (01-platform §19). */
  @Transactional
  public UserView setSignature(
      AuthenticatedUser me, long id, String fileName, byte[] bytes, InetAddress client) {
    UserAccount user = manageable(me, id);
    StoredFile file =
        files.save(
            SIGNATURE_CATEGORY,
            fileName,
            bytes,
            Set.of(FileType.PNG, FileType.JPG),
            me.userId(),
            ENTITY,
            user.getId().toString());
    user.setSignatureFileId(file.id());
    record(me, AuditAction.SIGNATURE_CHANGED, user, Map.of("fileId", file.id()), client);
    return view(user, clock.instant());
  }

  @Transactional
  public UserView removeSignature(AuthenticatedUser me, long id, InetAddress client) {
    UserAccount user = manageable(me, id);
    if (user.getSignatureFileId() != null) {
      user.setSignatureFileId(null);
      record(me, AuditAction.SIGNATURE_CHANGED, user, Map.of("removed", true), client);
    }
    return view(user, clock.instant());
  }

  /** The signature image, for an administrator allowed to manage this account. */
  @Transactional
  public FileStore.Opened signature(AuthenticatedUser me, long id) {
    UserAccount user = manageable(me, id);
    return Optional.ofNullable(user.getSignatureFileId())
        .flatMap(files::open)
        .orElseThrow(NotFoundException::new);
  }

  /** R-5: an administrator manages only accounts whose role has no more access than their own. */
  private UserAccount manageable(AuthenticatedUser me, long id) {
    UserAccount user = users.findForUpdateById(id).orElseThrow(NotFoundException::new);
    if (!roleAdmin
        .responsibilitiesOf(me.roleId())
        .containsAll(roleAdmin.responsibilitiesOf(user.getRole().getId()))) {
      throw new PermissionDeniedException(AccessError.ROLE_ABOVE_YOURS);
    }
    return user;
  }

  /** As {@link #manageable}, and never one's own account (own changes go through My Profile). */
  private UserAccount manageableOther(AuthenticatedUser me, long id) {
    if (id == me.userId()) {
      throw new BusinessRuleException(AccessError.OWN_ACCOUNT);
    }
    return manageable(me, id);
  }

  private Role assignable(AuthenticatedUser me, long roleId) {
    Role role = roles.findById(roleId).orElseThrow(NotFoundException::new);
    if (!role.isActive()) {
      throw new BusinessRuleException(AccessError.ROLE_NOT_ACTIVE);
    }
    if (!roleAdmin
        .responsibilitiesOf(me.roleId())
        .containsAll(roleAdmin.responsibilitiesOf(roleId))) {
      throw new PermissionDeniedException(AccessError.ROLE_ABOVE_YOURS);
    }
    return role;
  }

  private void requireAnotherActiveSuperAdmin(UserAccount leaving) {
    long others =
        jdbc.sql(
                "SELECT COUNT(*) FROM users u JOIN roles r ON r.id = u.role_id"
                    + " WHERE r.locked = TRUE AND u.status <> 'DISABLED' AND u.id <> :id")
            .param("id", leaving.getId())
            .query(Long.class)
            .single();
    if (others == 0) {
      throw new BusinessRuleException(AccessError.LAST_SUPER_ADMIN);
    }
  }

  private void requireLicenceRoom() {
    int max = maxAccounts();
    if (activeCount() >= max) {
      throw new BusinessRuleException(AccessError.LICENCE_LIMIT_REACHED, max);
    }
  }

  private void requireSignatoryDetails(
      boolean signatory, String qualification, String councilRegNo) {
    if (signatory && (isBlank(qualification) || isBlank(councilRegNo))) {
      throw new BusinessRuleException(AccessError.SIGNATORY_DETAILS_REQUIRED);
    }
  }

  private void requireGoodPassword(String password, String username, String fullName) {
    if (!passwords.meetsPolicy(password, username, fullName)) {
      throw new BusinessRuleException(AccessError.PASSWORD_POLICY, passwords.policy().describe());
    }
  }

  private void lockAccountRules() {
    jdbc.sql("SELECT id FROM roles WHERE locked = TRUE FOR UPDATE").query(Long.class).list();
  }

  private long activeCount() {
    return jdbc.sql("SELECT COUNT(*) FROM users WHERE status <> 'DISABLED'")
        .query(Long.class)
        .single();
  }

  int maxAccounts() {
    return jdbc.sql("SELECT CAST(value AS CHAR) FROM settings WHERE setting_key = :key")
        .param("key", MAX_ACCOUNTS_KEY)
        .query(String.class)
        .optional()
        .map(String::strip)
        .map(Integer::parseInt)
        .orElse(DEFAULT_MAX_ACCOUNTS);
  }

  private UserView view(UserAccount u, Instant now) {
    return new UserView(
        u.getId(),
        u.getUsername(),
        u.getFullName(),
        u.getPhone(),
        u.getDesignation(),
        u.getQualification(),
        u.getCouncilRegNo(),
        u.isSignatory(),
        u.getSignatureFileId() != null,
        u.getRole().getId(),
        u.getRole().getName(),
        u.getStatus() == UserStatus.DISABLED ? "DISABLED" : "ACTIVE",
        u.isLockedAt(now),
        u.isMfaEnabled(),
        u.isMustChangePassword(),
        u.getLastLoginAt() == null
            ? null
            : u.getLastLoginAt().atZone(clock.getZone()).toOffsetDateTime(),
        u.getVersion());
  }

  private void record(
      AuthenticatedUser me,
      AuditAction action,
      UserAccount user,
      Map<String, ?> details,
      InetAddress client) {
    audit.record(
        new AuditService.Entry(
            action,
            ENTITY,
            user.getId().toString(),
            me.userId(),
            details,
            client.getHostAddress(),
            me.workstationId()));
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }

  private static String blankToNull(String value) {
    return isBlank(value) ? null : Objects.requireNonNull(value).strip();
  }
}
