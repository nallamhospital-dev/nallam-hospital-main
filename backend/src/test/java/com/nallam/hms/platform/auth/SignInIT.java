package com.nallam.hms.platform.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nallam.hms.MutableClock;
import com.nallam.hms.TestcontainersConfiguration;
import com.nallam.hms.platform.audit.AuditChainVerifier;
import com.nallam.hms.platform.mfa.TotpCodes;
import com.nallam.hms.platform.settings.SettingsCache;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import java.time.Duration;
import java.util.List;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sign-in end to end against MySQL, through the real filters, sessions, cookies and CSRF
 * (01-platform §4.1–4.3, §12 acceptance tests 3–5, docs/ai/07 "Security tests").
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class SignInIT {

  private static final String LOGIN = "/api/v1/auth/login";
  private static final String TWO_STEP = "/api/v1/auth/two-step";
  private static final String LOGOUT = "/api/v1/auth/logout";
  private static final String ME = "/api/v1/auth/me";
  private static final String SESSION_COOKIE = "HMS_SESSION";
  private static final String PREFERENCES = "/api/v1/me/preferences";
  private static final String SWITCH = "/api/v1/settings/security/two-step";

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;
  @Autowired AuditChainVerifier chain;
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

  private ResultActions signIn(Browser browser, String username, String password) throws Exception {
    return browser.post(LOGIN, Map.of("username", username, "password", password));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }

  @Test
  void staffSignsInSeesOwnRoleAndSignsOut() throws Exception {
    UserAccount user = accounts.create("RECEPTION");
    Browser browser = new Browser(mvc).openSignInPage();

    signIn(browser, user.getUsername(), TestAccounts.PASSWORD)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.next").value("SIGNED_IN"))
        .andExpect(jsonPath("$.me.username").value(user.getUsername()))
        .andExpect(jsonPath("$.me.role.code").value("RECEPTION"))
        .andExpect(jsonPath("$.me.stage").value("FULL"))
        .andExpect(jsonPath("$.me.permissions.length()").value(26))
        .andExpect(jsonPath("$.me.idleMinutes").value(30))
        .andExpect(jsonPath("$.me.serverTime", containsString("+05:30")));
    assertThat(browser.cookie(SESSION_COOKIE)).isNotBlank();

    browser.get(ME).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(user.getId()));
    browser.post(LOGOUT).andExpect(status().isNoContent());
    browser.get(ME).andExpect(status().isUnauthorized());

    assertThat(accounts.auditCount(user.getId(), "USER_SIGNED_IN")).isEqualTo(1);
    assertThat(accounts.auditCount(user.getId(), "USER_SIGNED_OUT")).isEqualTo(1);
  }

  @Test
  void sessionCookieIsHttpOnlyStrictAndNamedForTheApp() throws Exception {
    UserAccount user = accounts.create("RECEPTION");
    List<String> setCookies =
        signIn(new Browser(mvc).openSignInPage(), user.getUsername(), TestAccounts.PASSWORD)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getHeaders("Set-Cookie");
    assertThat(setCookies)
        .filteredOn(h -> h.startsWith(SESSION_COOKIE + "="))
        .singleElement()
        .satisfies(
            h -> assertThat(h).contains("HttpOnly").contains("SameSite=Strict").contains("Path=/"));
    assertThat(setCookies).noneMatch(h -> h.startsWith("SESSION="));
  }

  @Test
  void usernameIsCaseAndSpaceInsensitive() throws Exception {
    UserAccount user = accounts.create("PHARMACY_STAFF");
    signIn(
            new Browser(mvc).openSignInPage(),
            "  " + user.getUsername().toUpperCase() + " ",
            TestAccounts.PASSWORD)
        .andExpect(status().isOk());
  }

  @Test
  void signInWithoutTheCsrfHeaderIsRefused() throws Exception {
    UserAccount user = accounts.create("RECEPTION");
    Browser browser = new Browser(mvc).withoutCsrfHeader().openSignInPage();
    signIn(browser, user.getUsername(), TestAccounts.PASSWORD)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SECURITY_CHECK_FAILED"));
  }

  @Test
  void unknownUserAndWrongPasswordGetTheSameAnswer() throws Exception {
    UserAccount user = accounts.create("RECEPTION");
    String wrongPassword =
        body(
            signIn(new Browser(mvc).openSignInPage(), user.getUsername(), "Wrong-Password-2026")
                .andExpect(status().isUnauthorized()));
    String unknownUser =
        body(
            signIn(new Browser(mvc).openSignInPage(), "nosuchuser", "Wrong-Password-2026")
                .andExpect(status().isUnauthorized()));

    assertThat(JsonPath.<String>read(unknownUser, "$.code"))
        .isEqualTo(JsonPath.read(wrongPassword, "$.code"))
        .isEqualTo("BAD_CREDENTIALS");
    assertThat(JsonPath.<String>read(unknownUser, "$.message"))
        .isEqualTo(JsonPath.read(wrongPassword, "$.message"))
        .isEqualTo("Wrong user name or password.");
  }

  @Test
  void disabledAccountCannotSignInAndIsNotRevealed() throws Exception {
    UserAccount user = accounts.create("NURSE");
    accounts.disable(user);
    signIn(new Browser(mvc).openSignInPage(), user.getUsername(), TestAccounts.PASSWORD)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
  }

  @Test
  void fifthWrongPasswordLocksTheAccountForFifteenMinutes() throws Exception {
    UserAccount user = accounts.create("BILLING");
    for (int i = 1; i <= 5; i++) {
      signIn(new Browser(mvc).openSignInPage(), user.getUsername(), "Wrong-Password-" + i)
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
    }
    signIn(new Browser(mvc).openSignInPage(), user.getUsername(), TestAccounts.PASSWORD)
        .andExpect(status().isLocked())
        .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"))
        .andExpect(
            jsonPath(
                "$.message", startsWith("Too many wrong attempts. Your account is locked until ")));
    assertThat(accounts.auditCount(user.getId(), "ACCOUNT_LOCKED")).isEqualTo(1);
    assertThat(accounts.auditCount(user.getId(), "LOGIN_FAILED")).isEqualTo(6);

    clock.advance(Duration.ofMinutes(16));
    signIn(new Browser(mvc).openSignInPage(), user.getUsername(), TestAccounts.PASSWORD)
        .andExpect(status().isOk());
  }

  @Test
  void tooManyTriesFromOneComputerAreSlowedDown() throws Exception {
    Browser browser = new Browser(mvc).openSignInPage();
    for (int i = 0; i < 5; i++) {
      signIn(browser, "nosuchuser", "Wrong-Password-2026").andExpect(status().isUnauthorized());
    }
    signIn(browser, "nosuchuser", "Wrong-Password-2026")
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"));
  }

  @Test
  void staffOnlyFromAllowedNetworksOwnerFromAnywhere() throws Exception {
    UserAccount staff = accounts.create("RECEPTION");
    signIn(
            new Browser(mvc, "203.0.113.5").openSignInPage(),
            staff.getUsername(),
            TestAccounts.PASSWORD)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("NETWORK_NOT_ALLOWED"));

    UserAccount owner = accounts.create("SUPER_ADMIN");
    signIn(
            new Browser(mvc, "203.0.113.6").openSignInPage(),
            owner.getUsername(),
            TestAccounts.PASSWORD)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.me.stage").value("MUST_SET_UP_TWO_STEP"))
        .andExpect(jsonPath("$.me.permissions.length()").value(0));
    assertThat(
            jdbc.sql("SELECT network_prefix FROM known_sign_in_networks WHERE user_id = :u")
                .param("u", owner.getId())
                .query(String.class)
                .list())
        .containsExactly("203.0.113.0/24");
  }

  @Test
  void signingInElsewhereEndsTheFirstSession() throws Exception {
    UserAccount user = accounts.create("LAB");
    Browser first = new Browser(mvc).openSignInPage();
    signIn(first, user.getUsername(), TestAccounts.PASSWORD).andExpect(status().isOk());
    first.get(ME).andExpect(status().isOk());

    signIn(new Browser(mvc).openSignInPage(), user.getUsername(), TestAccounts.PASSWORD)
        .andExpect(status().isOk());

    first
        .get(ME)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("SIGNED_IN_ELSEWHERE"))
        .andExpect(
            jsonPath("$.message")
                .value(
                    org.hamcrest.Matchers.startsWith(
                        "Your account was used to sign in on another computer")));
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM ended_sessions WHERE reason = 'SIGNED_IN_ELSEWHERE'")
                .query(Long.class)
                .single())
        .isPositive();
  }

  @Test
  void idleSessionExpires() throws Exception {
    UserAccount user = accounts.create("MRD");
    Browser browser = new Browser(mvc).openSignInPage();
    signIn(browser, user.getUsername(), TestAccounts.PASSWORD).andExpect(status().isOk());

    long longAgo = System.currentTimeMillis() - Duration.ofMinutes(31).toMillis();
    jdbc.sql(
            "UPDATE SPRING_SESSION SET LAST_ACCESS_TIME = :t, EXPIRY_TIME = :t"
                + " WHERE PRINCIPAL_NAME = :p")
        .param("t", longAgo)
        .param("p", "user:" + user.getId())
        .update();

    browser
        .get(ME)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"))
        .andExpect(
            jsonPath("$.message")
                .value("You were signed out after a period of inactivity. Please sign in again."));
  }

  @Test
  void sessionEndsTwelveHoursAfterSignInEvenWhenBusy() throws Exception {
    UserAccount user = accounts.create("SERVICE_COUNTER");
    Browser browser = new Browser(mvc).openSignInPage();
    signIn(browser, user.getUsername(), TestAccounts.PASSWORD).andExpect(status().isOk());
    for (int i = 0; i < 33; i++) {
      clock.advance(Duration.ofMinutes(20));
      browser.get(ME).andExpect(status().isOk());
    }

    clock.advance(Duration.ofHours(1).plusMinutes(1));
    browser
        .get(ME)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    browser.get(ME).andExpect(status().isUnauthorized());
  }

  @Test
  void changingPasswordFollowsThePolicy() throws Exception {
    UserAccount user = accounts.create("DOCTOR", true);
    Browser browser = new Browser(mvc).openSignInPage();
    signIn(browser, user.getUsername(), TestAccounts.PASSWORD)
        .andExpect(jsonPath("$.me.stage").value("MUST_CHANGE_PASSWORD"));
    browser.get("/api/v1/test-probe/rule").andExpect(status().isForbidden());

    changePassword(browser, "Not-My-Password-2026", "Godavari-Delta-Rain-77")
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("PASSWORD_CURRENT_WRONG"));
    changePassword(browser, TestAccounts.PASSWORD, "password1234")
        .andExpect(jsonPath("$.code").value("PASSWORD_POLICY"));
    changePassword(browser, TestAccounts.PASSWORD, TestAccounts.PASSWORD)
        .andExpect(jsonPath("$.code").value("PASSWORD_POLICY"));

    String before = browser.cookie(SESSION_COOKIE);
    changePassword(browser, TestAccounts.PASSWORD, "Godavari-Delta-Rain-77")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stage").value("FULL"))
        .andExpect(jsonPath("$.permissions.length()").value(9));
    assertThat(browser.cookie(SESSION_COOKIE)).isNotEqualTo(before);
    browser.get("/api/v1/test-probe/param?qty=1").andExpect(status().isOk());
    assertThat(accounts.auditCount(user.getId(), "PASSWORD_CHANGED")).isEqualTo(1);
  }

  private static ResultActions changePassword(Browser browser, String current, String next)
      throws Exception {
    return browser.post(
        "/api/v1/me/password", Map.of("currentPassword", current, "newPassword", next));
  }

  /** §4.3 and acceptance test 5: first sign-in → new password → two-step → full access. */
  @Test
  void firstSuperAdminSetsPasswordAndTwoStepThenSignsInWithCodes() throws Exception {
    Browser browser = new Browser(mvc).openSignInPage();
    signIn(browser, "owner", "Test-Only-Hospital-Passphrase-2026")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.me.stage").value("MUST_CHANGE_PASSWORD"))
        .andExpect(jsonPath("$.me.permissions.length()").value(0));
    browser.get("/api/v1/test-probe/owner-only").andExpect(status().isForbidden());

    String newPassword = "Hosur-Hills-Morning-Fog-2026";
    changePassword(browser, "Test-Only-Hospital-Passphrase-2026", newPassword)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stage").value("MUST_SET_UP_TWO_STEP"));

    String setup = body(browser.post("/api/v1/me/two-step/setup").andExpect(status().isOk()));
    assertThat(JsonPath.<String>read(setup, "$.qrImage")).startsWith("data:image/svg+xml;base64,");
    String key = JsonPath.read(setup, "$.manualKey");
    String wrong = TotpCodes.codeFor(key, clock.instant()).equals("000000") ? "111111" : "000000";
    browser
        .post("/api/v1/me/two-step/confirm", Map.of("code", wrong))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TWO_STEP_INVALID"));
    String confirmed =
        body(
            browser
                .post(
                    "/api/v1/me/two-step/confirm",
                    Map.of("code", TotpCodes.codeFor(key, clock.instant())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recoveryCodes.length()").value(10))
                .andExpect(jsonPath("$.me.stage").value("FULL"))
                .andExpect(jsonPath("$.me.twoStepEnabled").value(true))
                .andExpect(jsonPath("$.me.permissions.length()").value(115)));
    List<String> recoveryCodes = JsonPath.read(confirmed, "$.recoveryCodes");
    browser.get("/api/v1/test-probe/owner-only").andExpect(status().isOk());
    browser.post(LOGOUT).andExpect(status().isNoContent());
    browser.openSignInPage();

    // Next sign-in: password, then the code. The code used a moment ago is refused (P-17).
    String usedCode = TotpCodes.codeFor(key, clock.instant());
    clock.advance(Duration.ofSeconds(31));
    signIn(browser, "owner", newPassword)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.next").value("TWO_STEP"))
        .andExpect(jsonPath("$.me").doesNotExist());
    browser.get(ME).andExpect(status().isUnauthorized());
    browser
        .post(TWO_STEP, Map.of("code", usedCode))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("TWO_STEP_INVALID"));
    String pendingSession = browser.cookie(SESSION_COOKIE);
    browser
        .post(TWO_STEP, Map.of("code", TotpCodes.codeFor(key, clock.instant())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.next").value("SIGNED_IN"))
        .andExpect(jsonPath("$.me.stage").value("FULL"));
    assertThat(browser.cookie(SESSION_COOKIE)).isNotEqualTo(pendingSession);
    browser.post(LOGOUT).andExpect(status().isNoContent());
    browser.openSignInPage();

    // A recovery code works once.
    signIn(browser, "owner", newPassword).andExpect(jsonPath("$.next").value("TWO_STEP"));
    browser
        .post(TWO_STEP, Map.of("recoveryCode", recoveryCodes.getFirst().toLowerCase()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.next").value("SIGNED_IN"));
    browser.post(LOGOUT).andExpect(status().isNoContent());
    browser.openSignInPage();
    signIn(browser, "owner", newPassword).andExpect(jsonPath("$.next").value("TWO_STEP"));
    browser
        .post(TWO_STEP, Map.of("recoveryCode", recoveryCodes.getFirst()))
        .andExpect(status().isUnauthorized());

    long ownerId = users.findByUsername("owner").orElseThrow().getId();
    assertThat(accounts.auditCount(ownerId, "MFA_ENROLLED")).isEqualTo(1);
    assertThat(accounts.auditCount(ownerId, "RECOVERY_CODE_USED")).isEqualTo(1);
  }

  /** D-026: the Super Admin can switch two-step sign-in off and on again in production. */
  @Test
  void superAdminSwitchesTwoStepOffAndOnWithTheirPassword() throws Exception {
    jdbc.sql("UPDATE settings SET value = CAST('false' AS JSON) WHERE setting_key = :k")
        .param("k", "security.twoStepRequired")
        .update();
    settingsCache.clear();
    try {
      UserAccount owner = accounts.create("SUPER_ADMIN");
      UserAccount admin = accounts.create("ADMIN");
      UserAccount reception = accounts.create("RECEPTION");

      Browser ownerBrowser = new Browser(mvc).openSignInPage();
      signIn(ownerBrowser, owner.getUsername(), TestAccounts.PASSWORD)
          .andExpect(jsonPath("$.next").value("SIGNED_IN"))
          .andExpect(jsonPath("$.me.stage").value("FULL"));
      signIn(new Browser(mvc).openSignInPage(), admin.getUsername(), TestAccounts.PASSWORD)
          .andExpect(jsonPath("$.me.stage").value("FULL"));

      Browser receptionBrowser = new Browser(mvc).openSignInPage();
      signIn(receptionBrowser, reception.getUsername(), TestAccounts.PASSWORD)
          .andExpect(status().isOk());
      receptionBrowser.get(SWITCH).andExpect(status().isForbidden());
      receptionBrowser
          .put(SWITCH, Map.of("on", false, "currentPassword", TestAccounts.PASSWORD))
          .andExpect(status().isForbidden());

      ownerBrowser
          .get(SWITCH)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.available").value(true))
          .andExpect(jsonPath("$.on").value(false));
      ownerBrowser
          .put(SWITCH, Map.of("on", true, "currentPassword", "Not-My-Password-2026"))
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("PASSWORD_CURRENT_WRONG"));
      ownerBrowser.put(SWITCH, Map.of("on", true)).andExpect(status().isBadRequest());
      ownerBrowser
          .put(SWITCH, Map.of("on", true, "currentPassword", TestAccounts.PASSWORD))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.on").value(true));
      assertThat(accounts.auditCount(owner.getId(), "SETTING_CHANGED")).isEqualTo(1);

      signIn(new Browser(mvc).openSignInPage(), admin.getUsername(), TestAccounts.PASSWORD)
          .andExpect(jsonPath("$.me.stage").value("MUST_SET_UP_TWO_STEP"));
    } finally {
      jdbc.sql("UPDATE settings SET value = CAST('true' AS JSON) WHERE setting_key = :k")
          .param("k", "security.twoStepRequired")
          .update();
      settingsCache.clear();
    }
  }

  @Test
  void screenPreferencesAreKeptOnTheAccount() throws Exception {
    UserAccount reception = accounts.create("RECEPTION");
    Browser browser = new Browser(mvc).openSignInPage();
    signIn(browser, reception.getUsername(), TestAccounts.PASSWORD)
        .andExpect(jsonPath("$.me.preferences.theme").value("LIGHT"))
        .andExpect(jsonPath("$.me.preferences.sidebarCollapsed").value(false));

    browser
        .put(PREFERENCES, Map.of("theme", "DARK", "sidebarCollapsed", true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.preferences.theme").value("DARK"));
    browser
        .put(PREFERENCES, Map.of("theme", "PINK", "sidebarCollapsed", true))
        .andExpect(status().isBadRequest());
    browser.put(PREFERENCES, Map.of("theme", "DARK")).andExpect(status().isBadRequest());

    // Another computer, same person: the choice follows the account, not the browser.
    signIn(new Browser(mvc).openSignInPage(), reception.getUsername(), TestAccounts.PASSWORD)
        .andExpect(jsonPath("$.me.preferences.theme").value("DARK"))
        .andExpect(jsonPath("$.me.preferences.sidebarCollapsed").value(true));
  }

  @Test
  void screenPreferencesNeedAFullSignIn() throws Exception {
    UserAccount fresh = accounts.create("RECEPTION", true);
    Browser browser = new Browser(mvc).openSignInPage();
    signIn(browser, fresh.getUsername(), TestAccounts.PASSWORD)
        .andExpect(jsonPath("$.me.stage").value("MUST_CHANGE_PASSWORD"));

    browser
        .put(PREFERENCES, Map.of("theme", "DARK", "sidebarCollapsed", false))
        .andExpect(status().isForbidden());
  }

  @Test
  void twoStepWithoutAPasswordStepIsRefused() throws Exception {
    new Browser(mvc)
        .openSignInPage()
        .post(TWO_STEP, Map.of("code", "123456"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NOT_SIGNED_IN"));
  }

  @Test
  void auditChainHoldsAndAnyEditBreaksIt() throws Exception {
    UserAccount user = accounts.create("STORE_INCHARGE");
    Browser browser = new Browser(mvc).openSignInPage();
    signIn(browser, user.getUsername(), "Wrong-Password-2026");
    signIn(browser, user.getUsername(), TestAccounts.PASSWORD).andExpect(status().isOk());
    assertThat(chain.firstBrokenRow()).isEmpty();

    long last =
        jdbc.sql("SELECT MAX(id) FROM audit_logs WHERE user_id = :u")
            .param("u", user.getId())
            .query(Long.class)
            .single();
    String original =
        jdbc.sql("SELECT action FROM audit_logs WHERE id = :id")
            .param("id", last)
            .query(String.class)
            .single();
    try {
      jdbc.sql("UPDATE audit_logs SET action = 'LOGIN_FAILED' WHERE id = :id")
          .param("id", last)
          .update();
      assertThat(chain.firstBrokenRow()).contains(last);
    } finally {
      jdbc.sql("UPDATE audit_logs SET action = :a WHERE id = :id")
          .param("a", original)
          .param("id", last)
          .update();
    }
    assertThat(chain.firstBrokenRow()).isEmpty();
  }
}
