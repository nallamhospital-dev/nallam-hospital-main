package com.nallam.hms.platform.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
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

/** Step 1.9: workstation lock (P-9, acceptance 6), audit log search and export, own activity. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class AuditAndWorkstationsIT {

  private static final String LOGIN = "/api/v1/auth/login";
  private static final String DEVICE = "HMS_DEVICE";

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;

  private TestAccounts accounts;

  @BeforeEach
  void setUp() {
    accounts = new TestAccounts(users, roles, passwords, tx, jdbc, clock);
    accounts.allowLoopbackNetwork();
    setFlag("security.twoStepRequired", false);
  }

  @AfterEach
  void restore() {
    setFlag("workstations.enforce", false);
    setFlag("security.twoStepRequired", true);
    jdbc.sql("DELETE FROM workstation_roles").update();
  }

  private void setFlag(String key, boolean on) {
    jdbc.sql("UPDATE settings SET value = CAST(:v AS JSON) WHERE setting_key = :k")
        .param("v", Boolean.toString(on))
        .param("k", key)
        .update();
    settingsCache.clear();
  }

  private Browser signedIn(UserAccount user) throws Exception {
    Browser browser = new Browser(mvc);
    browser
        .openSignInPage()
        .post(LOGIN, Map.of("username", user.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(status().isOk());
    return browser;
  }

  private ResultActions signIn(Browser browser, UserAccount user) throws Exception {
    return browser
        .openSignInPage()
        .post(LOGIN, Map.of("username", user.getUsername(), "password", TestAccounts.PASSWORD));
  }

  private static <T> T read(ResultActions result, String path) throws Exception {
    return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
  }

  private long roleId(String code) {
    return jdbc.sql("SELECT id FROM roles WHERE code = :c")
        .param("c", code)
        .query(Long.class)
        .single();
  }

  @Test
  void aRoleWithAWorkstationSignsInOnlyAtIt() throws Exception {
    UserAccount owner = accounts.create("SUPER_ADMIN");
    UserAccount lab = accounts.create("LAB");
    UserAccount nurse = accounts.create("NURSE");
    Browser counter = signedIn(owner);

    ResultActions made =
        counter
            .post(
                "/api/v1/workstations",
                Map.of(
                    "name",
                    "Lab counter",
                    "location",
                    "Ground floor",
                    "roleIds",
                    List.of(roleId("LAB"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.code").value(Matchers.startsWith("WS-")))
            .andExpect(jsonPath("$.thisComputer").value(true))
            .andExpect(header().string("Set-Cookie", Matchers.containsString("HttpOnly")))
            .andExpect(header().string("Set-Cookie", Matchers.containsString("SameSite=Strict")));
    int id = read(made, "$.id");
    String secret = counter.cookie(DEVICE);
    assertThat(secret).hasSizeGreaterThanOrEqualTo(43);
    assertThat(
            jdbc.sql("SELECT device_key_hash FROM workstations WHERE id = :id")
                .param("id", id)
                .query(String.class)
                .single())
        .hasSize(64)
        .isNotEqualTo(secret);
    counter
        .post("/api/v1/workstations", Map.of("name", "Again", "roleIds", List.of(roleId("LAB"))))
        .andExpect(status().isConflict());

    int version = read(counter.get("/api/v1/workstations"), "$.enforceVersion");
    counter
        .put("/api/v1/workstations/enforce", Map.of("enforce", true, "version", version))
        .andExpect(jsonPath("$.enforce").value(true));

    signIn(new Browser(mvc), lab)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("WORKSTATION_NOT_ALLOWED"));
    Browser atCounter = new Browser(mvc);
    atCounter.setCookie(DEVICE, secret);
    signIn(atCounter, lab).andExpect(status().isOk());
    signIn(new Browser(mvc), nurse).andExpect(status().isOk());

    counter.post("/api/v1/workstations/" + id + "/revoke").andExpect(status().isNoContent());
    Browser revoked = new Browser(mvc);
    revoked.setCookie(DEVICE, secret);
    signIn(revoked, lab).andExpect(jsonPath("$.code").value("WORKSTATION_NOT_ALLOWED"));

    assertThat(accounts.auditCount(owner.getId(), "WORKSTATION_REGISTERED")).isEqualTo(1);
    assertThat(accounts.auditCount(owner.getId(), "WORKSTATION_REVOKED")).isEqualTo(1);
    signedIn(accounts.create("ADMIN"))
        .get("/api/v1/workstations")
        .andExpect(status().isForbidden());
  }

  @Test
  void theAuditLogIsSearchedExportedAndTheExportIsRecorded() throws Exception {
    UserAccount owner = accounts.create("SUPER_ADMIN");
    UserAccount nurse = accounts.create("NURSE");
    signedIn(nurse);
    Browser ownerBrowser = signedIn(owner);
    String today = LocalDate.now(clock).toString();

    ResultActions found =
        ownerBrowser
            .get("/api/v1/audit-logs?userId=" + nurse.getId() + "&action=USER_SIGNED_IN")
            .andExpect(status().isOk());
    List<String> names = read(found, "$.rows[*].username");
    assertThat(names).containsExactly(nurse.getUsername());

    ResultActions csv =
        ownerBrowser
            .get(
                "/api/v1/audit-logs?format=csv&from="
                    + today
                    + "&to="
                    + today
                    + "&userId="
                    + nurse.getId())
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", Matchers.startsWith("text/csv")))
            .andExpect(
                header().string("Content-Disposition", Matchers.containsString("attachment")));
    String body = csv.andReturn().getResponse().getContentAsString();
    assertThat(body).startsWith("Timestamp,User,Name,Action").contains("USER_SIGNED_IN");
    assertThat(accounts.auditCount(owner.getId(), "AUDIT_EXPORTED")).isEqualTo(1);

    ownerBrowser
        .get("/api/v1/audit-logs?from=" + today + "&to=2020-01-01")
        .andExpect(jsonPath("$.code").value("BAD_RANGE"));
    ownerBrowser.get("/api/v1/audit-logs/chain").andExpect(jsonPath("$.verified").value(true));
    signedIn(accounts.create("ADMIN")).get("/api/v1/audit-logs").andExpect(status().isOk());
    ownerBrowser
        .get("/api/v1/audit-logs?page=2147483647")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows").isEmpty());
    signedIn(accounts.create("RECEPTION"))
        .get("/api/v1/audit-logs")
        .andExpect(status().isForbidden());
  }

  @Test
  void everyoneSeesOnlyTheirOwnRecentActivity() throws Exception {
    UserAccount nurse = accounts.create("NURSE");
    Browser browser = signedIn(nurse);
    List<String> actions = read(browser.get("/api/v1/auth/me/activity"), "$[*].action");
    assertThat(actions).containsExactly("USER_SIGNED_IN");
    new Browser(mvc).get("/api/v1/auth/me/activity").andExpect(status().isUnauthorized());
  }
}
