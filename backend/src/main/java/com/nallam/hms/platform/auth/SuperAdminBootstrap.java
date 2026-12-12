package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.audit.AuditAction;
import com.nallam.hms.platform.audit.AuditService;
import com.nallam.hms.platform.config.DbTime;
import com.nallam.hms.platform.config.HmsProperties;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.Role;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * First start only (01-platform §4.3, K01 §7): with no account at all, creates one Super Admin from
 * SUPERADMIN_USERNAME / SUPERADMIN_INITIAL_PASSWORD, who must change the password at first sign-in.
 * Refuses to start rather than create an account with a weak or missing password.
 */
@Component
class SuperAdminBootstrap implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(SuperAdminBootstrap.class);
  private static final String FULL_NAME = "Super Admin";

  private final UserAccountRepository users;
  private final RoleRepository roles;
  private final PasswordService passwords;
  private final AuditService audit;
  private final TransactionTemplate tx;
  private final Clock clock;
  private final HmsProperties.Bootstrap settings;
  private final SignInPolicy policy;

  SuperAdminBootstrap(
      UserAccountRepository users,
      RoleRepository roles,
      PasswordService passwords,
      AuditService audit,
      TransactionTemplate tx,
      Clock clock,
      HmsProperties properties,
      SignInPolicy policy) {
    this.users = users;
    this.roles = roles;
    this.passwords = passwords;
    this.audit = audit;
    this.tx = tx;
    this.clock = clock;
    this.settings = properties.bootstrap();
    this.policy = policy;
  }

  @Override
  public void run(ApplicationArguments args) {
    tx.executeWithoutResult(status -> createIfNoUsers());
  }

  private void createIfNoUsers() {
    if (users.count() > 0) {
      return;
    }
    String username = settings.superAdminUsername().trim().toLowerCase(Locale.ROOT);
    String password = settings.superAdminPassword();
    if (password == null || password.isBlank()) {
      throw new IllegalStateException(
          "No user account exists. Set SUPERADMIN_INITIAL_PASSWORD to create the first Super Admin.");
    }
    if (!passwords.meetsPolicy(password, username, FULL_NAME)) {
      throw new IllegalStateException(
          "SUPERADMIN_INITIAL_PASSWORD is too weak. "
              + passwords.policy().describe()
              + " It must not contain the user name.");
    }
    Role superAdmin =
        roles
            .findByCode(SignInPolicy.SUPER_ADMIN)
            .orElseThrow(() -> new IllegalStateException("Role SUPER_ADMIN is missing"));
    Instant now = DbTime.millis(clock.instant());
    UserAccount owner = UserAccount.create(username, FULL_NAME, superAdmin, "pending", now);
    users.saveAndFlush(owner);
    owner.changePassword(passwords.store(owner.getId(), password, now), now);
    if (policy.forcePasswordChange()) {
      owner.requirePasswordChange();
    }
    audit.record(
        new AuditService.Entry(
            AuditAction.USER_CREATED,
            "USER",
            owner.getId().toString(),
            null,
            Map.of("role", SignInPolicy.SUPER_ADMIN, "by", "first-start"),
            null,
            null));
    log.info("First Super Admin created userId={}", owner.getId());
  }
}
