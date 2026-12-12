package com.nallam.hms.platform.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nallam.hms.MutableClock;
import com.nallam.hms.TestcontainersConfiguration;
import com.nallam.hms.platform.audit.AuditChainVerifier;
import com.nallam.hms.platform.settings.SettingsCache;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** Roles made from responsibilities and the User Accounts actions (01-platform §4.4, §19). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class RolesAndUsersIT {

  private static final String LOGIN = "/api/v1/auth/login";
  private static final String ROLES = "/api/v1/roles";
  private static final String USERS = "/api/v1/users";
  private static final String RESPONSIBILITIES = "/api/v1/responsibilities";
  private static final String TWO_STEP_KEY = "security.twoStepRequired";
  private static final String NEW_PASSWORD = "Godavari-Delta-Paddy-27";
  private static final AtomicInteger NEXT = new AtomicInteger();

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
  private UserAccount owner;
  private Browser ownerBrowser;

  @BeforeEach
  void setUp() throws Exception {
    accounts = new TestAccounts(users, roles, passwords, tx, jdbc, clock);
    accounts.allowLoopbackNetwork();
    // The owner works without a phone in these tests; two-step itself is tested in SignInIT.
    setTwoStepSwitch(false);
    // Every test class shares one database, so earlier tests' accounts would fill the licence.
    jdbc.sql(
            "UPDATE settings SET value = CAST('1000' AS JSON) WHERE setting_key = 'users.maxAccounts'")
        .update();
    settingsCache.clear();
    owner = accounts.create("SUPER_ADMIN");
    ownerBrowser = signedIn(owner.getUsername(), TestAccounts.PASSWORD);
  }

  @AfterEach
  void restore() {
    setTwoStepSwitch(true);
    jdbc.sql(
            "UPDATE settings SET value = CAST('10' AS JSON) WHERE setting_key = 'users.maxAccounts'")
        .update();
    settingsCache.clear();
  }

  private void setTwoStepSwitch(boolean on) {
    jdbc.sql("UPDATE settings SET value = CAST(:v AS JSON) WHERE setting_key = :k")
        .param("v", Boolean.toString(on))
        .param("k", TWO_STEP_KEY)
        .update();
    settingsCache.clear();
  }

  private Browser signedIn(String username, String password) throws Exception {
    Browser browser = new Browser(mvc).openSignInPage();
    browser
        .post(LOGIN, Map.of("username", username, "password", password))
        .andExpect(status().isOk());
    return browser;
  }

  private static String uniqueName(String base) {
    return base + " " + NEXT.incrementAndGet();
  }

  private static Map<String, Object> role(String name, List<String> codes) {
    Map<String, Object> body = new HashMap<>();
    body.put("name", name);
    body.put("description", "Made in a test");
    body.put("needsTwoStep", false);
    body.put("responsibilities", codes);
    return body;
  }

  private static Map<String, Object> user(String username, long roleId) {
    Map<String, Object> body = new HashMap<>();
    body.put("username", username);
    body.put("fullName", "Test Person");
    body.put("phone", "+91 90000 00000");
    body.put("roleId", roleId);
    body.put("signatory", false);
    body.put("temporaryPassword", NEW_PASSWORD);
    return body;
  }

  private static <T> T read(ResultActions result, String path) throws Exception {
    return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
  }

  private long createRole(String name, List<String> codes) throws Exception {
    return ((Number)
            read(
                ownerBrowser.post(ROLES, role(name, codes)).andExpect(status().isCreated()),
                "$.id"))
        .longValue();
  }

  private int roleVersion(long id) {
    return jdbc.sql("SELECT version FROM roles WHERE id = :id")
        .param("id", id)
        .query(Integer.class)
        .single();
  }

  private String roleCode(long id) {
    return jdbc.sql("SELECT code FROM roles WHERE id = :id")
        .param("id", id)
        .query(String.class)
        .single();
  }

  private long roleIdOf(String code) {
    return roles.findByCode(code).orElseThrow().getId();
  }

  @Test
  void superAdminMakesARoleFromResponsibilitiesAndGivesItToANewUser() throws Exception {
    ownerBrowser
        .get(RESPONSIBILITIES)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(8))
        .andExpect(jsonPath("$[0].name").value("Patients"))
        .andExpect(jsonPath("$[7].name").value("Platform"));

    String name = uniqueName("Night Pharmacy");
    long roleId = createRole(name, List.of("pharmacy.bill", "patient.view"));
    ownerBrowser
        .post(ROLES, role("  " + name.toUpperCase() + " ", List.of("patient.view")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ROLE_NAME_TAKEN"));
    ownerBrowser
        .post(ROLES, role(uniqueName("Empty"), List.of()))
        .andExpect(status().isBadRequest());
    ownerBrowser
        .post(ROLES, role(uniqueName("Sneaky"), List.of("patient.view", "settings.manage")))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("RESPONSIBILITY_RESERVED"));
    ownerBrowser
        .post(ROLES, role(uniqueName("Typo"), List.of("patient.viewall")))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("RESPONSIBILITY_UNKNOWN"));

    String username = "night" + NEXT.incrementAndGet();
    ResultActions created =
        ownerBrowser
            .post(USERS, user(username, roleId))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.roleName").value(name))
            .andExpect(jsonPath("$.mustChangePassword").value(true));
    long userId = ((Number) read(created, "$.id")).longValue();
    ownerBrowser
        .post(USERS, user(username, roleId))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"));
    ownerBrowser.post(USERS, user("Bad Name", roleId)).andExpect(status().isBadRequest());
    Map<String, Object> weak = user("weak" + NEXT.incrementAndGet(), roleId);
    weak.put("temporaryPassword", "nallam123");
    ownerBrowser
        .post(USERS, weak)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("PASSWORD_POLICY"));

    new Browser(mvc)
        .openSignInPage()
        .post(LOGIN, Map.of("username", username, "password", NEW_PASSWORD))
        .andExpect(jsonPath("$.me.stage").value("MUST_CHANGE_PASSWORD"));
    assertThat(accounts.auditCount(owner.getId(), "ROLE_CREATED")).isEqualTo(1);
    assertThat(accounts.auditCount(owner.getId(), "USER_CREATED")).isEqualTo(1);
    assertThat(users.findById(userId).orElseThrow().getRole().getId()).isEqualTo(roleId);
    assertThat(chain.firstBrokenRow()).isEmpty();
  }

  @Test
  void aRoleChangeReachesOpenSessionsOnTheNextClick() throws Exception {
    long roleId = createRole(uniqueName("User Desk"), List.of("users.manage", "patient.view"));
    UserAccount desk = accounts.create(roleCode(roleId));
    Browser deskBrowser = signedIn(desk.getUsername(), TestAccounts.PASSWORD);
    deskBrowser.get(USERS).andExpect(status().isOk());

    Map<String, Object> narrower = role(uniqueName("User Desk"), List.of("patient.view"));
    narrower.put("version", roleVersion(roleId));
    ownerBrowser
        .put(ROLES + "/" + roleId, narrower)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.responsibilities", not(hasItem("users.manage"))));

    deskBrowser.get(USERS).andExpect(status().isForbidden());
    deskBrowser
        .get("/api/v1/auth/me")
        .andExpect(jsonPath("$.role.name").value(narrower.get("name")));

    narrower.put("version", 0);
    ownerBrowser
        .put(ROLES + "/" + roleId, narrower)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STALE_VERSION"));
    assertThat(accounts.auditCount(owner.getId(), "ROLE_UPDATED")).isEqualTo(1);
  }

  @Test
  void theSuperAdminRoleIsLocked() throws Exception {
    long superAdmin = roleIdOf("SUPER_ADMIN");
    Map<String, Object> body = role("Super Admin", List.of("patient.view"));
    body.put("version", roleVersion(superAdmin));
    ownerBrowser
        .put(ROLES + "/" + superAdmin, body)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("ROLE_LOCKED"));
    ownerBrowser
        .post(ROLES + "/" + superAdmin + "/disable?version=" + roleVersion(superAdmin))
        .andExpect(jsonPath("$.code").value("ROLE_LOCKED"));
  }

  @Test
  void aRoleInUseCannotBeSwitchedOffAndASwitchedOffRoleCannotBeGiven() throws Exception {
    long roleId = createRole(uniqueName("Ward Clerk"), List.of("patient.view"));
    UserAccount clerk = accounts.create(roleCode(roleId));
    ownerBrowser
        .post(ROLES + "/" + roleId + "/disable?version=" + roleVersion(roleId))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("ROLE_IN_USE"));

    ownerBrowser.post(USERS + "/" + clerk.getId() + "/disable").andExpect(status().isOk());
    ownerBrowser
        .post(ROLES + "/" + roleId + "/disable?version=" + roleVersion(roleId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false));
    ownerBrowser
        .post(USERS, user("clerk" + NEXT.incrementAndGet(), roleId))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("ROLE_NOT_ACTIVE"));
    ownerBrowser
        .post(USERS + "/" + clerk.getId() + "/enable")
        .andExpect(jsonPath("$.code").value("ROLE_NOT_ACTIVE"));
  }

  @Test
  void nobodyGivesMoreAccessThanTheyHave() throws Exception {
    long deskRole = createRole(uniqueName("User Desk"), List.of("users.manage", "patient.view"));
    UserAccount desk = accounts.create(roleCode(deskRole));
    Browser deskBrowser = signedIn(desk.getUsername(), TestAccounts.PASSWORD);

    deskBrowser
        .post(USERS, user("recep" + NEXT.incrementAndGet(), roleIdOf("RECEPTION")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ROLE_ABOVE_YOURS"));
    deskBrowser
        .post(
            USERS + "/" + owner.getId() + "/password-reset",
            Map.of("temporaryPassword", NEW_PASSWORD))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ROLE_ABOVE_YOURS"));
    deskBrowser.post(USERS + "/" + owner.getId() + "/disable").andExpect(status().isForbidden());
    deskBrowser
        .post(ROLES, role(uniqueName("Mine"), List.of("patient.view")))
        .andExpect(status().isForbidden());
    deskBrowser
        .post(USERS, user("peer" + NEXT.incrementAndGet(), deskRole))
        .andExpect(status().isCreated());
  }

  @Test
  void ownAccountAndOwnRoleAreNotChangedFromThisScreen() throws Exception {
    ownerBrowser
        .post(USERS + "/" + owner.getId() + "/disable")
        .andExpect(jsonPath("$.code").value("OWN_ACCOUNT"));
    Map<String, Object> body = new HashMap<>();
    body.put("fullName", "Owner");
    body.put("roleId", roleIdOf("ADMIN"));
    body.put("signatory", false);
    body.put("version", users.findById(owner.getId()).orElseThrow().getVersion());
    ownerBrowser
        .patch(USERS + "/" + owner.getId(), body)
        .andExpect(jsonPath("$.code").value("OWN_ROLE_CHANGE"));
  }

  @Test
  void theLicenceLimitsActiveAccounts() throws Exception {
    long active =
        jdbc.sql("SELECT COUNT(*) FROM users WHERE status <> 'DISABLED'")
            .query(Long.class)
            .single();
    jdbc.sql("UPDATE settings SET value = CAST(:v AS JSON) WHERE setting_key = 'users.maxAccounts'")
        .param("v", Long.toString(active))
        .update();
    settingsCache.clear();
    ownerBrowser
        .get(USERS)
        .andExpect(jsonPath("$.maxAccounts").value((int) active))
        .andExpect(jsonPath("$.activeAccounts").value((int) active));
    ownerBrowser
        .post(USERS, user("extra" + NEXT.incrementAndGet(), roleIdOf("RECEPTION")))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("LICENCE_LIMIT_REACHED"));
  }

  @Test
  void adminActionsEndTheUsersSessions() throws Exception {
    UserAccount nurse = accounts.create("NURSE");
    Browser nurseBrowser = signedIn(nurse.getUsername(), TestAccounts.PASSWORD);

    ownerBrowser
        .post(USERS + "/" + nurse.getId() + "/password-reset", Map.of("temporaryPassword", "short"))
        .andExpect(jsonPath("$.code").value("PASSWORD_POLICY"));
    ownerBrowser
        .post(
            USERS + "/" + nurse.getId() + "/password-reset",
            Map.of("temporaryPassword", NEW_PASSWORD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mustChangePassword").value(true));
    nurseBrowser
        .get("/api/v1/auth/me")
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("SESSION_ENDED_BY_ADMIN"));

    Browser again = signedIn(nurse.getUsername(), NEW_PASSWORD);
    ownerBrowser
        .post(USERS + "/" + nurse.getId() + "/end-sessions")
        .andExpect(jsonPath("$.ended").value(1));
    again
        .get("/api/v1/auth/me")
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("SESSION_ENDED_BY_ADMIN"));

    ownerBrowser
        .post(USERS + "/" + nurse.getId() + "/unlock")
        .andExpect(jsonPath("$.code").value("NOT_LOCKED"));
    ownerBrowser
        .post(USERS + "/" + nurse.getId() + "/two-step-reset")
        .andExpect(jsonPath("$.code").value("NO_TWO_STEP"));
    assertThat(accounts.auditCount(owner.getId(), "PASSWORD_RESET")).isEqualTo(1);
    assertThat(accounts.auditCount(owner.getId(), "SESSIONS_ENDED")).isEqualTo(1);
  }

  @Test
  void aSignatoryNeedsQualificationAndRegistration() throws Exception {
    Map<String, Object> body = user("path" + NEXT.incrementAndGet(), roleIdOf("LAB"));
    body.put("signatory", true);
    body.put("qualification", "MD (Pathology)");
    ownerBrowser
        .post(USERS, body)
        .andExpect(jsonPath("$.code").value("SIGNATORY_DETAILS_REQUIRED"));
    body.put("councilRegNo", "TNMC 61234");
    ownerBrowser
        .post(USERS, body)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.signatory").value(true));
  }

  @Test
  void theTwoStepTickOnARoleAsksItsUsersForTheirPhone() throws Exception {
    Map<String, Object> body = role(uniqueName("Billing Senior"), List.of("billing.view"));
    body.put("needsTwoStep", true);
    long roleId =
        ((Number) read(ownerBrowser.post(ROLES, body).andExpect(status().isCreated()), "$.id"))
            .longValue();
    UserAccount senior = accounts.create(roleCode(roleId));
    setTwoStepSwitch(true);
    new Browser(mvc)
        .openSignInPage()
        .post(LOGIN, Map.of("username", senior.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(jsonPath("$.me.stage").value("MUST_SET_UP_TWO_STEP"));
  }

  @Test
  void onlyPermittedUsersReachTheseScreens() throws Exception {
    UserAccount reception = accounts.create("RECEPTION");
    Browser browser = signedIn(reception.getUsername(), TestAccounts.PASSWORD);
    browser.get(USERS).andExpect(status().isForbidden());
    browser.get(ROLES).andExpect(status().isForbidden());
    browser.get(RESPONSIBILITIES).andExpect(status().isForbidden());
    browser
        .post(USERS, user("outsider" + NEXT.incrementAndGet(), roleIdOf("RECEPTION")))
        .andExpect(status().isForbidden());
  }
}
