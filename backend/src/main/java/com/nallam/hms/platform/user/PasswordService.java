package com.nallam.hms.platform.user;

import com.nallam.hms.platform.auth.SignInPolicy;
import com.nallam.hms.platform.config.DbTime;
import com.nallam.hms.platform.config.HmsProperties;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Sets passwords: policy, reuse check against the last N, hashing and history (P-2). */
@Service
public class PasswordService {

  private final PasswordHasher hasher;
  private final PasswordPolicy policy;
  private final SignInPolicy signIn;
  private final JdbcClient jdbc;
  private final ZoneId zone;

  public PasswordService(
      PasswordHasher hasher, SignInPolicy signIn, JdbcClient jdbc, HmsProperties properties) {
    this.hasher = hasher;
    this.signIn = signIn;
    this.jdbc = jdbc;
    this.zone = properties.timezone();
    this.policy =
        signIn.passwordStrictChecks()
            ? PasswordPolicy.withBundledList(
                signIn.passwordMinLength(), SignInPolicy.PASSWORD_MAX_LENGTH)
            : PasswordPolicy.lengthOnly(
                signIn.passwordMinLength(), SignInPolicy.PASSWORD_MAX_LENGTH);
  }

  public boolean matches(String password, String hash) {
    return hasher.matches(password, hash);
  }

  public boolean meetsPolicy(String password, String username, String fullName) {
    return policy.accepts(password, username, fullName);
  }

  public PasswordPolicy policy() {
    return policy;
  }

  /** True when the password is one of the user's last N (the current one included). */
  @Transactional(propagation = Propagation.MANDATORY)
  public boolean isRecentlyUsed(long userId, String password) {
    if (!policy.isStrict()) {
      return false;
    }
    List<String> recent =
        jdbc.sql(
                "SELECT password_hash FROM password_history WHERE user_id = :user"
                    + " ORDER BY id DESC LIMIT :n")
            .param("user", userId)
            .param("n", signIn.passwordHistory())
            .query(String.class)
            .list();
    return recent.stream().anyMatch(hash -> hasher.matches(password, hash));
  }

  /** Hashes and stores the new password and keeps only the last N in the history. */
  @Transactional(propagation = Propagation.MANDATORY)
  public String store(long userId, String password, Instant now) {
    String hash = hasher.hash(password);
    jdbc.sql(
            "INSERT INTO password_history (user_id, password_hash, created_at)"
                + " VALUES (:user, :hash, :at)")
        .param("user", userId)
        .param("hash", hash)
        .param("at", DbTime.toDb(now, zone))
        .update();
    jdbc.sql(
            """
            DELETE FROM password_history WHERE user_id = :user AND id NOT IN (
              SELECT id FROM (SELECT id FROM password_history WHERE user_id = :user
                              ORDER BY id DESC LIMIT :n) keep)
            """)
        .param("user", userId)
        .param("n", signIn.passwordHistory())
        .update();
    return hash;
  }
}
