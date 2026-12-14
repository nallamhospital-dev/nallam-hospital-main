package com.nallam.hms.platform.user;

import java.time.Clock;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Laptops only (D-049): sets the owner's password from DEV_OWNER_PASSWORD at start-up, so a
 * developer who forgot their local password gets back in. Never loaded under stage or prod; a real
 * "forgot password" with a one-time code for owner and admin comes later.
 */
@Component
@Profile("dev")
class DevOwnerPasswordReset implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DevOwnerPasswordReset.class);

  private final JdbcClient jdbc;
  private final PasswordHasher hasher;
  private final Clock clock;
  private final String username;
  private final String password;

  DevOwnerPasswordReset(
      JdbcClient jdbc,
      PasswordHasher hasher,
      Clock clock,
      @Value("${hms.bootstrap.super-admin-username:owner}") String username,
      @Value("${hms.dev.owner-password:}") String password) {
    this.jdbc = jdbc;
    this.hasher = hasher;
    this.clock = clock;
    this.username = username;
    this.password = password;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (password.isBlank()) {
      return;
    }
    int changed =
        jdbc.sql(
                """
                UPDATE users SET password_hash = :hash, password_changed_at = :at,
                  must_change_password = FALSE, failed_count = 0, locked_until = NULL,
                  status = 'ACTIVE', version = version + 1
                WHERE username = :username
                """)
            .param("hash", hasher.hash(password))
            .param("at", LocalDateTime.now(clock))
            .param("username", username)
            .update();
    if (changed == 1) {
      log.warn("Dev only: the password of '{}' was set from DEV_OWNER_PASSWORD", username);
    } else {
      log.warn("Dev only: no user '{}' to reset; it is created at first start", username);
    }
  }
}
