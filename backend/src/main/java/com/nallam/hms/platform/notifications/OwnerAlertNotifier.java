package com.nallam.hms.platform.notifications;

import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.Notice.Severity;
import com.nallam.hms.platform.auth.OwnerAlert;
import com.nallam.hms.platform.auth.SignInPolicy;
import java.util.Set;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Turns the Owner alerts of 01-platform §10 into critical bell messages for the Super Admin. Runs
 * in the transaction that raised the alert, so a change that is rolled back sends nothing.
 */
@Component
class OwnerAlertNotifier {

  private static final Set<String> OWNER = Set.of(SignInPolicy.SUPER_ADMIN);

  private final NotificationStore store;
  private final JdbcClient jdbc;

  OwnerAlertNotifier(NotificationStore store, JdbcClient jdbc) {
    this.store = store;
    this.jdbc = jdbc;
  }

  @EventListener
  void on(OwnerAlert alert) {
    Notice notice =
        switch (alert) {
          case OwnerAlert.AccountLocked a ->
              critical(
                      "ACCOUNT_LOCKED",
                      "Account locked: " + username(a.userId()),
                      "Too many wrong passwords. It opens again by itself, or unlock it in User"
                          + " Accounts.")
                  .about("USER", Long.toString(a.userId()));
          case OwnerAlert.TwoStepSwitched a ->
              critical(
                      "TWO_STEP_SWITCHED",
                      "Two-step sign-in switched " + (a.on() ? "on" : "off"),
                      "Changed by " + username(a.byUserId()) + ".")
                  .by(a.byUserId());
          case OwnerAlert.RoleGainedPlatformResponsibility a ->
              critical(
                      "ROLE_GAINED_PLATFORM",
                      "A role was given system responsibilities",
                      roleName(a.roleId())
                          + " can now: "
                          + String.join(", ", a.codes().stream().sorted().toList())
                          + ".")
                  .about("ROLE", Long.toString(a.roleId()))
                  .by(a.byUserId());
          case OwnerAlert.NetworkSettingChanged a ->
              critical(
                      "NETWORK_CHANGED",
                      "Network access changed",
                      a.key() + ": " + a.value() + " (by " + username(a.byUserId()) + ").")
                  .by(a.byUserId());
          case OwnerAlert.PrivilegedSignInFromNewNetwork a ->
              critical(
                      "NEW_NETWORK_SIGN_IN",
                      "Sign-in from a new network: " + username(a.userId()),
                      "From "
                          + a.network()
                          + ". If this was not expected, end their sessions in User"
                          + " Accounts.")
                  .about("USER", Long.toString(a.userId()));
        };
    store.send(notice);
  }

  private static Notice critical(String type, String title, String message) {
    return Notice.toRoles(type, Severity.CRITICAL, title, message, OWNER);
  }

  private String username(long userId) {
    return jdbc.sql("SELECT username FROM users WHERE id = :id")
        .param("id", userId)
        .query(String.class)
        .optional()
        .orElse("unknown account");
  }

  private String roleName(long roleId) {
    return jdbc.sql("SELECT name FROM roles WHERE id = :id")
        .param("id", roleId)
        .query(String.class)
        .optional()
        .orElse("A role");
  }
}
