package com.nallam.hms.platform.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nallam.hms.MutableClock;
import com.nallam.hms.TestcontainersConfiguration;
import com.nallam.hms.platform.settings.SettingsCache;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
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

/** Sign-ins allowed per user at the same time, set by the Owner (D-046). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class SessionLimitIT {

  private static final String LOGIN = "/api/v1/auth/login";
  private static final String ME = "/api/v1/auth/me";
  private static final String SESSIONS = "/api/v1/settings/security/sessions";
  private static final String RULES = "/api/v1/settings/security/sign-in-rules";

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;

  private TestAccounts accounts;
  private Browser owner;

  @BeforeEach
  void setUp() throws Exception {
    accounts = new TestAccounts(users, roles, passwords, tx, jdbc, clock);
    accounts.allowLoopbackNetwork();
    setTwoStep(false);
    owner = signedIn(accounts.create("SUPER_ADMIN"));
  }

  @AfterEach
  void restore() {
    jdbc.sql(
            "UPDATE settings SET value = CAST('1' AS JSON)"
                + " WHERE setting_key = 'security.maxSessionsPerUser'")
        .update();
    setTwoStep(true);
  }

  private void setTwoStep(boolean on) {
    jdbc.sql(
            "UPDATE settings SET value = CAST(:v AS JSON)"
                + " WHERE setting_key = 'security.twoStepRequired'")
        .param("v", Boolean.toString(on))
        .update();
    settingsCache.clear();
  }

  private Browser signedIn(UserAccount user) throws Exception {
    Browser browser = new Browser(mvc).openSignInPage();
    browser
        .post(LOGIN, Map.of("username", user.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(status().isOk());
    return browser;
  }

  private int currentVersion() throws Exception {
    String body = owner.get(SESSIONS).andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$.version");
  }

  private void setLimit(int limit) throws Exception {
    owner
        .put(SESSIONS, Map.of("maxSessionsPerUser", limit, "version", currentVersion()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.maxSessionsPerUser").value(limit));
  }

  @Test
  void startsAtOneAndTheRulesSayOne() throws Exception {
    owner
        .get(SESSIONS)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.maxSessionsPerUser").value(1));
    owner.get(RULES).andExpect(jsonPath("$.sessionsPerUser").value(1));
  }

  @Test
  void limitTwoKeepsTwoBrowsersAndAThirdSignInEndsTheOldest() throws Exception {
    setLimit(2);
    owner.get(RULES).andExpect(jsonPath("$.sessionsPerUser").value(2));
    UserAccount user = accounts.create("LAB");

    Browser first = signedIn(user);
    Browser second = signedIn(user);
    first.get(ME).andExpect(status().isOk());
    second.get(ME).andExpect(status().isOk());

    Browser third = signedIn(user);
    first
        .get(ME)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("SIGNED_IN_ELSEWHERE"));
    second.get(ME).andExpect(status().isOk());
    third.get(ME).andExpect(status().isOk());
  }

  @Test
  void limitOneKeepsTodaysBehaviour() throws Exception {
    UserAccount user = accounts.create("LAB");
    Browser first = signedIn(user);
    Browser second = signedIn(user);
    first
        .get(ME)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("SIGNED_IN_ELSEWHERE"));
    second.get(ME).andExpect(status().isOk());
  }

  @Test
  void theChangeIsAuditedWithPlainNumbers() throws Exception {
    setLimit(3);
    String details =
        jdbc.sql(
                "SELECT CONCAT(JSON_TYPE(JSON_EXTRACT(details, '$.after')), ' ',"
                    + " JSON_EXTRACT(details, '$.before'), '->', JSON_EXTRACT(details, '$.after'))"
                    + " FROM audit_logs WHERE action = 'SETTING_CHANGED'"
                    + " AND entity_id = 'security.maxSessionsPerUser' ORDER BY id DESC LIMIT 1")
            .query(String.class)
            .single();
    assertThat(details).isEqualTo("INTEGER 1->3");
  }

  @Test
  void aStaleVersionOrAnOutOfRangeNumberIsRefused() throws Exception {
    int version = currentVersion();
    owner
        .put(SESSIONS, Map.of("maxSessionsPerUser", 6, "version", version))
        .andExpect(status().isBadRequest());
    owner
        .put(SESSIONS, Map.of("maxSessionsPerUser", 0, "version", version))
        .andExpect(status().isBadRequest());
    owner
        .put(SESSIONS, Map.of("maxSessionsPerUser", 2, "version", version + 7))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STALE_VERSION"));
  }

  @Test
  void onlyTheOwnerMayChangeIt() throws Exception {
    int version = currentVersion();
    Browser admin = signedIn(accounts.create("ADMIN"));
    admin.get(SESSIONS).andExpect(status().isForbidden());
    admin
        .put(SESSIONS, Map.of("maxSessionsPerUser", 3, "version", version))
        .andExpect(status().isForbidden());
    Browser reception = signedIn(accounts.create("RECEPTION"));
    reception
        .put(SESSIONS, Map.of("maxSessionsPerUser", 3, "version", version))
        .andExpect(status().isForbidden());
    owner.get(SESSIONS).andExpect(jsonPath("$.maxSessionsPerUser").value(1));
  }
}
