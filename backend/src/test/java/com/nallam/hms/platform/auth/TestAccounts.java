package com.nallam.hms.platform.auth;

import com.nallam.hms.platform.config.DbTime;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates accounts straight in the database for sign-in tests (the User Accounts screen comes with
 * the Roles task). Every account gets a unique user name so tests never share one.
 */
public final class TestAccounts {

  public static final String PASSWORD = "Kaveri-River-Monsoon-26";
  private static final AtomicInteger NEXT = new AtomicInteger();

  private final UserAccountRepository users;
  private final RoleRepository roles;
  private final PasswordService passwords;
  private final TransactionTemplate tx;
  private final JdbcClient jdbc;
  private final Clock clock;

  public TestAccounts(
      UserAccountRepository users,
      RoleRepository roles,
      PasswordService passwords,
      TransactionTemplate tx,
      JdbcClient jdbc,
      Clock clock) {
    this.users = users;
    this.roles = roles;
    this.passwords = passwords;
    this.tx = tx;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** An account that has already chosen its own password. */
  public UserAccount create(String roleCode) {
    return create(roleCode, false);
  }

  public UserAccount create(String roleCode, boolean mustChangePassword) {
    String username = roleCode.toLowerCase().replace("_", "") + NEXT.incrementAndGet();
    return tx.execute(
        status -> {
          var now = DbTime.millis(clock.instant());
          UserAccount user =
              UserAccount.create(
                  username, "Test " + roleCode, roles.findByCode(roleCode).orElseThrow(), "x", now);
          users.saveAndFlush(user);
          user.changePassword(passwords.store(user.getId(), PASSWORD, now), now);
          if (mustChangePassword) {
            user.requirePasswordChange();
          }
          return users.saveAndFlush(user);
        });
  }

  public void disable(UserAccount user) {
    jdbc.sql("UPDATE users SET status = 'DISABLED' WHERE id = :id")
        .param("id", user.getId())
        .update();
  }

  public void allowLoopbackNetwork() {
    jdbc.sql("INSERT IGNORE INTO allowed_networks (cidr, label) VALUES ('127.0.0.0/8', 'tests')")
        .update();
  }

  public int auditCount(long userId, String action) {
    return jdbc.sql("SELECT COUNT(*) FROM audit_logs WHERE user_id = :u AND action = :a")
        .param("u", userId)
        .param("a", action)
        .query(Integer.class)
        .single();
  }
}
