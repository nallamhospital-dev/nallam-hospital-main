package com.nallam.hms.platform.auth;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nallam.hms.MutableClock;
import com.nallam.hms.TestcontainersConfiguration;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sign-in in the staging environment (D-026, D-039): simple passwords, no two-step code, no network
 * lock, and the app says it is staging. The values come from the real application-lower-env.yml
 * (the profile dev and staging both include); the cookie settings stay the test profile's.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "lower-env"})
@Import(TestcontainersConfiguration.class)
class StagingSignInIT {

  private static final String SWITCH = "/api/v1/settings/security/two-step";

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;

  private TestAccounts accounts;

  @BeforeEach
  void setUp() {
    accounts = new TestAccounts(users, roles, passwords, tx, jdbc, clock);
    accounts.allowLoopbackNetwork();
  }

  @Test
  void ownerSignsInWithoutACodeAndMayUseASimplePassword() throws Exception {
    UserAccount owner = accounts.create("SUPER_ADMIN");
    Browser browser = new Browser(mvc).openSignInPage();
    browser
        .post(
            "/api/v1/auth/login",
            Map.of("username", owner.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.next").value("SIGNED_IN"))
        .andExpect(jsonPath("$.me.stage").value("FULL"))
        .andExpect(jsonPath("$.me.environment").value("STAGING"))
        .andExpect(jsonPath("$.me.passwordRules.minLength").value(4))
        .andExpect(
            jsonPath("$.me.passwordRules.description")
                .value("Password must be 4 or more characters."));

    browser
        .post(
            "/api/v1/me/password",
            Map.of("currentPassword", TestAccounts.PASSWORD, "newPassword", "abc"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.message").value("Password must be 4 or more characters."));
    browser
        .post(
            "/api/v1/me/password",
            Map.of("currentPassword", TestAccounts.PASSWORD, "newPassword", "demo"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stage").value("FULL"));

    browser.post("/api/v1/auth/logout").andExpect(status().isNoContent());
    browser.openSignInPage();
    browser
        .post("/api/v1/auth/login", Map.of("username", owner.getUsername(), "password", "demo"))
        .andExpect(jsonPath("$.next").value("SIGNED_IN"));

    browser.get(SWITCH).andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false));
    browser
        .put(SWITCH, Map.of("on", true, "currentPassword", "demo"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TWO_STEP_NOT_AVAILABLE"));
    browser
        .post("/api/v1/me/two-step/setup")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TWO_STEP_NOT_AVAILABLE"));
  }

  @Test
  void staffSignInFromAnyNetworkButTheWorkstationLockStays() throws Exception {
    UserAccount reception = accounts.create("RECEPTION");
    new Browser(mvc, "203.0.113.9")
        .openSignInPage()
        .post(
            "/api/v1/auth/login",
            Map.of("username", reception.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.next").value("SIGNED_IN"))
        .andExpect(jsonPath("$.me.environment").value("STAGING"));
  }
}
