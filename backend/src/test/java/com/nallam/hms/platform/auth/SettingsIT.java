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
import java.util.List;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** Settings → Hospital and Hospital Network Access (01-platform §3, §16, P-8). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class SettingsIT {

  private static final String LOGIN = "/api/v1/auth/login";
  private static final String HOSPITAL = "/api/v1/settings/hospital";
  private static final String NETWORKS = "/api/v1/allowed-networks";

  /** A documentation address (RFC 5737): never on the allowed list. */
  private static final String OUTSIDE = "203.0.113.9";

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;

  private TestAccounts accounts;
  private UserAccount owner;

  @BeforeEach
  void setUp() {
    accounts = new TestAccounts(users, roles, passwords, tx, jdbc, clock);
    accounts.allowLoopbackNetwork();
    setFlag("security.twoStepRequired", false);
    owner = accounts.create("SUPER_ADMIN");
  }

  @AfterEach
  void restore() {
    setFlag("security.twoStepRequired", true);
    setFlag("network.restrictStaff", true);
    setFlag("network.ownerAnywhere", true);
    jdbc.sql(
            "UPDATE settings SET value = JSON_QUOTE('Nallam Hospital') WHERE setting_key = 'hospital.name'")
        .update();
    settingsCache.clear();
    jdbc.sql("UPDATE settings SET value = JSON_QUOTE('') WHERE setting_key = 'hospital.gstin'")
        .update();
    settingsCache.clear();
    jdbc.sql("DELETE FROM allowed_networks WHERE cidr <> '127.0.0.0/8'").update();
  }

  private static final String BRANDING = "/api/v1/settings/branding";

  private void setFlag(String key, boolean on) {
    jdbc.sql("UPDATE settings SET value = CAST(:v AS JSON) WHERE setting_key = :k")
        .param("v", Boolean.toString(on))
        .param("k", key)
        .update();
    settingsCache.clear();
  }

  private Browser signedIn(Browser browser, UserAccount user) throws Exception {
    browser
        .openSignInPage()
        .post(LOGIN, Map.of("username", user.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(status().isOk());
    return browser;
  }

  private static <T> T read(ResultActions result, String path) throws Exception {
    return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
  }

  private static int versionOf(ResultActions list, String key) throws Exception {
    List<Integer> found = read(list, "$[?(@.key == '" + key + "')].version");
    return found.getFirst();
  }

  @Test
  void settingsAreReadFromMemoryAndAChangeThroughTheAppShowsAtOnce() throws Exception {
    Browser visitor = new Browser(mvc);
    visitor.get(BRANDING).andExpect(jsonPath("$['hospital.name']").value("Nallam Hospital"));
    jdbc.sql(
            "UPDATE settings SET value = JSON_QUOTE('Changed Behind The App')"
                + " WHERE setting_key = 'hospital.name'")
        .update();
    visitor.get(BRANDING).andExpect(jsonPath("$['hospital.name']").value("Nallam Hospital"));

    settingsCache.clear();
    Browser ownerBrowser = signedIn(new Browser(mvc), owner);
    int nameVersion = versionOf(ownerBrowser.get(HOSPITAL), "hospital.name");
    ownerBrowser
        .patch(
            HOSPITAL,
            Map.of(
                "changes",
                List.of(
                    Map.of(
                        "key", "hospital.name", "value", "Nallam Care", "version", nameVersion))))
        .andExpect(status().isOk());
    visitor.get(BRANDING).andExpect(jsonPath("$['hospital.name']").value("Nallam Care"));
  }

  @Test
  void theOwnerRenamesTheHospitalAndTheSignInPageShowsIt() throws Exception {
    new Browser(mvc)
        .get("/api/v1/settings/branding")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$['hospital.name']").value("Nallam Hospital"))
        .andExpect(jsonPath("$['hospital.gstin']").doesNotExist());

    Browser ownerBrowser = signedIn(new Browser(mvc), owner);
    ResultActions list = ownerBrowser.get(HOSPITAL).andExpect(status().isOk());
    int nameVersion = versionOf(list, "hospital.name");
    int gstinVersion = versionOf(list, "hospital.gstin");

    ownerBrowser
        .patch(
            HOSPITAL,
            Map.of(
                "changes",
                List.of(
                    Map.of("key", "hospital.gstin", "value", "33ABC", "version", gstinVersion))))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("INVALID_VALUE"));
    ownerBrowser
        .patch(
            HOSPITAL,
            Map.of(
                "changes",
                List.of(Map.of("key", "network.ownerAnywhere", "value", "false", "version", 0))))
        .andExpect(jsonPath("$.code").value("UNKNOWN_SETTING"));
    ownerBrowser
        .patch(
            HOSPITAL,
            Map.of(
                "changes",
                List.of(
                    Map.of("key", "hospital.name", "value", "Nallam", "version", nameVersion + 5))))
        .andExpect(status().isConflict());

    ownerBrowser
        .patch(
            HOSPITAL,
            Map.of(
                "changes",
                List.of(
                    Map.of(
                        "key",
                        "hospital.name",
                        "value",
                        "  Nallam   Multispeciality Hospital ",
                        "version",
                        nameVersion),
                    Map.of(
                        "key",
                        "hospital.gstin",
                        "value",
                        "33abcde1234f1z5",
                        "version",
                        gstinVersion))))
        .andExpect(status().isOk());

    new Browser(mvc)
        .get("/api/v1/settings/branding")
        .andExpect(jsonPath("$['hospital.name']").value("Nallam Multispeciality Hospital"));
    ownerBrowser
        .get(HOSPITAL)
        .andExpect(jsonPath("$[?(@.key == 'hospital.gstin')].value").value("33ABCDE1234F1Z5"));
    assertThat(accounts.auditCount(owner.getId(), "HOSPITAL_SETUP_CHANGED")).isEqualTo(2);
  }

  @Test
  void theOwnerSeesTheSignInRulesButCannotChangeThemHere() throws Exception {
    Browser ownerBrowser = signedIn(new Browser(mvc), owner);
    ownerBrowser
        .get("/api/v1/settings/security/sign-in-rules")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.idleMinutes").value(30))
        .andExpect(jsonPath("$.lockoutAttempts").value(5));
    ownerBrowser
        .put("/api/v1/settings/security/sign-in-rules", Map.of("idleMinutes", 600))
        .andExpect(status().is4xxClientError());
  }

  @Test
  void staffCannotReadOrChangeSettings() throws Exception {
    Browser reception = signedIn(new Browser(mvc), accounts.create("RECEPTION"));
    reception.get("/api/v1/settings/security/sign-in-rules").andExpect(status().isForbidden());
    reception.get(HOSPITAL).andExpect(status().isForbidden());
    reception.get(NETWORKS).andExpect(status().isForbidden());
    reception
        .post(NETWORKS, Map.of("label", "Mine", "address", "198.51.100.7"))
        .andExpect(status().isForbidden());
  }

  @Test
  void theOwnerKeepsTheListOfAllowedConnections() throws Exception {
    Browser ownerBrowser = signedIn(new Browser(mvc), owner);
    ownerBrowser
        .post(NETWORKS, Map.of("label", "Typo", "address", "117.193.52"))
        .andExpect(jsonPath("$.code").value("NETWORK_INVALID"));
    ownerBrowser
        .post(NETWORKS, Map.of("label", "Whole ISP", "address", "49.0.0.0/8"))
        .andExpect(jsonPath("$.code").value("NETWORK_TOO_WIDE"));
    ResultActions added =
        ownerBrowser
            .post(NETWORKS, Map.of("label", "Reception broadband", "address", " 49.204.118.77/24 "))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.cidr").value("49.204.118.0/24"));
    long id = ((Number) read(added, "$.id")).longValue();
    ownerBrowser
        .post(NETWORKS, Map.of("label", "Again", "address", "49.204.118.0/24"))
        .andExpect(status().isConflict());

    ownerBrowser
        .post(NETWORKS + "/" + id + "/disable")
        .andExpect(jsonPath("$.active").value(false));
    ownerBrowser.delete(NETWORKS + "/" + id).andExpect(status().isNoContent());
    ownerBrowser
        .get(NETWORKS)
        .andExpect(jsonPath("$.networks[?(@.id == " + id + ")]").isEmpty())
        .andExpect(jsonPath("$.yourAddress").isNotEmpty());
    assertThat(accounts.auditCount(owner.getId(), "NETWORK_CHANGED")).isEqualTo(3);
  }

  @Test
  void switchingTheNetworkLockDecidesWhereStaffSignIn() throws Exception {
    UserAccount reception = accounts.create("RECEPTION");
    new Browser(mvc, OUTSIDE)
        .openSignInPage()
        .post(LOGIN, Map.of("username", reception.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(jsonPath("$.code").value("NETWORK_NOT_ALLOWED"));

    Browser ownerBrowser = signedIn(new Browser(mvc), owner);
    ResultActions now = ownerBrowser.get(NETWORKS);
    int restrictVersion = read(now, "$.switches.restrictStaffVersion");
    int anywhereVersion = read(now, "$.switches.ownerAnywhereVersion");
    ownerBrowser
        .put(
            NETWORKS + "/switches",
            Map.of(
                "restrictStaff",
                false,
                "restrictStaffVersion",
                restrictVersion,
                "ownerAnywhere",
                true,
                "ownerAnywhereVersion",
                anywhereVersion))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restrictStaff").value(false));

    new Browser(mvc, OUTSIDE)
        .openSignInPage()
        .post(LOGIN, Map.of("username", reception.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(status().isOk());
  }

  @Test
  void theOwnerCannotLockThemselvesOut() throws Exception {
    Browser away = signedIn(new Browser(mvc, OUTSIDE), owner);
    ResultActions now = away.get(NETWORKS);
    int restrictVersion = read(now, "$.switches.restrictStaffVersion");
    int anywhereVersion = read(now, "$.switches.ownerAnywhereVersion");
    away.put(
            NETWORKS + "/switches",
            Map.of(
                "restrictStaff",
                true,
                "restrictStaffVersion",
                restrictVersion,
                "ownerAnywhere",
                false,
                "ownerAnywhereVersion",
                anywhereVersion))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("WOULD_LOCK_YOU_OUT"));
  }
}
