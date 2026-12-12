package com.nallam.hms.patient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nallam.hms.MutableClock;
import com.nallam.hms.TestcontainersConfiguration;
import com.nallam.hms.platform.auth.Browser;
import com.nallam.hms.platform.auth.TestAccounts;
import com.nallam.hms.platform.settings.SettingsCache;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

/** Phase 2 "done when": Reception registers; other roles only search and view (K04 §10). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PatientIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;

  @Autowired MutableClock clock;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;
  private final Map<String, Browser> signedIn = new ConcurrentHashMap<>();

  /** One real account per role, signed in once, with exactly the seeded permissions. */
  private Browser as(String role) throws Exception {
    Browser existing = signedIn.get(role);
    if (existing != null) {
      return existing;
    }
    Browser browser = fresh(role);
    signedIn.put(role, browser);
    return browser;
  }

  /** A new account and sign-in; one browser per thread, as at real counters. */
  private Browser fresh(String role) throws Exception {
    TestAccounts accounts = new TestAccounts(users, roles, passwords, tx, jdbc, clock);
    accounts.allowLoopbackNetwork();
    jdbc.sql(
            "UPDATE settings SET value = CAST('false' AS JSON) WHERE setting_key = 'security.twoStepRequired'")
        .update();
    settingsCache.clear();
    UserAccount user = accounts.create(role);
    Browser browser = new Browser(mvc);
    browser
        .openSignInPage()
        .post(
            "/api/v1/auth/login",
            Map.of("username", user.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(status().isOk());
    return browser;
  }

  private static String uniqueMobile() {
    return "9" + String.format("%09d", Math.abs(System.nanoTime()) % 1_000_000_000L);
  }

  private Map<String, Object> form(String name, String mobile) {
    Map<String, Object> f = new java.util.HashMap<>();
    f.put("fullName", name);
    f.put("gender", "F");
    f.put("age", 34);
    f.put("mobile", mobile);
    f.put("city", "Hosur");
    return f;
  }

  private ResultActions register(String role, Map<String, Object> form, boolean different)
      throws Exception {
    return as(role).post("/api/v1/patients", Map.of("patient", form, "differentPerson", different));
  }

  private static <T> T read(ResultActions r, String path) throws Exception {
    return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
  }

  @Test
  void receptionRegistersAndGetsAPatientIdAtOnce() throws Exception {
    String mobile = uniqueMobile();
    ResultActions made =
        register("RECEPTION", form("  Lakshmi   Narayanan ", mobile), false)
            .andExpect(status().isCreated())
            .andExpect(
                jsonPath("$.uhid").value(org.hamcrest.Matchers.matchesPattern("NH-UH-\\d{6}")))
            .andExpect(jsonPath("$.fullName").value("Lakshmi Narayanan"))
            .andExpect(jsonPath("$.dobEstimated").value(true))
            .andExpect(jsonPath("$.registrationFeeStatus").value("NOT_APPLICABLE"));
    int id = read(made, "$.id");
    assertThat(
            jdbc.sql(
                    "SELECT COUNT(*) FROM audit_logs WHERE action = 'PATIENT_REGISTERED' AND entity_id = :id")
                .param("id", Integer.toString(id))
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    String uhid = read(made, "$.uhid");
    as("LAB")
        .get("/api/v1/patients/by-uhid/" + uhid)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id));
  }

  @Test
  void otherRolesSearchAndViewButCannotRegisterOrEdit() throws Exception {
    String mobile = uniqueMobile();
    int id = read(register("RECEPTION", form("Selvi Raman", mobile), false), "$.id");
    for (String role : List.of("LAB", "DOCTOR", "NURSE", "BILLING")) {
      as(role)
          .get("/api/v1/patients?q=" + mobile.substring(4))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.rows[0].id").value(id));
      register(role, form("Someone Else", uniqueMobile()), false).andExpect(status().isForbidden());
    }
    as("PHARMACY_STAFF")
        .put("/api/v1/patients/" + id, Map.of("patient", form("X Y", mobile), "version", 0))
        .andExpect(status().isForbidden());
    register("PHARMACY_STAFF", form("Walk In Person", uniqueMobile()), false)
        .andExpect(status().isCreated());
  }

  @Test
  void theSameMobileOrNameAndAgeNeedsAConfirmation() throws Exception {
    String mobile = uniqueMobile();
    register("RECEPTION", form("Meena Kumari", mobile), false).andExpect(status().isCreated());

    register("RECEPTION", form("Arun Kumar", mobile), false)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("POSSIBLE_DUPLICATE"));
    register("RECEPTION", form("meena  KUMARI", uniqueMobile()), false)
        .andExpect(jsonPath("$.code").value("POSSIBLE_DUPLICATE"));
    Map<String, Object> older = form("Meena Kumari", uniqueMobile());
    older.put("age", 60);
    register("RECEPTION", older, false).andExpect(status().isCreated());

    List<Boolean> strong =
        read(
            as("RECEPTION")
                .post(
                    "/api/v1/patients/duplicate-check",
                    Map.of("fullName", "Meena Kumari", "mobile", mobile)),
            "$[*].strong");
    assertThat(strong).contains(true);
    register("RECEPTION", form("Arun Kumar", mobile), true).andExpect(status().isCreated());
  }

  @Test
  void badInputIsRefusedWithTheFieldNamed() throws Exception {
    register("RECEPTION", form("Ravi", "5123456789"), false)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors[0].field").value("patient.mobile"));
    Map<String, Object> noAge = form("Ravi Shankar", uniqueMobile());
    noAge.remove("age");
    register("RECEPTION", noAge, false).andExpect(jsonPath("$.code").value("BIRTH_DATE_REQUIRED"));
    Map<String, Object> future = form("Ravi Shankar", uniqueMobile());
    future.remove("age");
    future.put("dob", "2999-01-01");
    register("RECEPTION", future, false).andExpect(jsonPath("$.code").value("BIRTH_DATE_REQUIRED"));
  }

  @Test
  void anEditKeepsThePatientIdAndRecordsOnlyFieldNames() throws Exception {
    String mobile = uniqueMobile();
    ResultActions made = register("RECEPTION", form("Kavitha Devi", mobile), false);
    int id = read(made, "$.id");
    String uhid = read(made, "$.uhid");
    Map<String, Object> changed = form("Kavitha Devi", mobile);
    changed.put("allergies", "Penicillin");
    as("RECEPTION")
        .put("/api/v1/patients/" + id, Map.of("patient", changed, "version", 0))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.uhid").value(uhid))
        .andExpect(jsonPath("$.allergies").value("Penicillin"))
        .andExpect(jsonPath("$.version").value(1));
    String details =
        jdbc.sql(
                "SELECT details FROM audit_logs WHERE action = 'PATIENT_UPDATED' AND entity_id = :id")
            .param("id", Integer.toString(id))
            .query(String.class)
            .single();
    assertThat(details).contains("allergies").doesNotContain("Penicillin");
    as("RECEPTION")
        .put("/api/v1/patients/" + id, Map.of("patient", changed, "version", 0))
        .andExpect(jsonPath("$.code").value("CHANGED"));
  }

  @Test
  void tenCountersAtOnceNeverShareAPatientId() throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(10);
    List<Callable<String>> jobs = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      Browser counter = fresh("RECEPTION");
      Map<String, Object> f = form("Parallel Person " + (char) ('A' + i), uniqueMobile());
      jobs.add(
          () ->
              read(
                  counter.post("/api/v1/patients", Map.of("patient", f, "differentPerson", true)),
                  "$.uhid"));
    }
    Set<String> ids = new HashSet<>();
    for (Future<String> f : pool.invokeAll(jobs)) {
      ids.add(f.get());
    }
    pool.shutdown();
    assertThat(ids).hasSize(10);
  }

  @Test
  void searchFindsByNameWordPatientIdAndMobile() throws Exception {
    String mobile = uniqueMobile();
    ResultActions made = register("RECEPTION", form("Fathima Begum Sulthana", mobile), false);
    String uhid = read(made, "$.uhid");
    for (String q : List.of("begum", "Fath", uhid, mobile.substring(3, 9))) {
      List<String> found =
          read(
              as("NURSE")
                  .get(
                      "/api/v1/patients?q="
                          + java.net.URLEncoder.encode(q, java.nio.charset.StandardCharsets.UTF_8)),
              "$.rows[*].uhid");
      assertThat(found).as(q).contains(uhid);
    }
    List<String> none = read(as("NURSE").get("/api/v1/patients?q=%25"), "$.rows[*].uhid");
    assertThat(none).doesNotContain(uhid);
    mvc.perform(get("/api/v1/patients")).andExpect(status().isUnauthorized());
  }

  @Test
  void theListSortsByAnAllowedColumnOnlyAndPagesStayStable() throws Exception {
    String tag = "Zsort" + System.nanoTime() % 1_000_000;
    for (String first : List.of("Charan", "Abhi", "Bala")) {
      register("RECEPTION", form(tag + " " + first, uniqueMobile()), false)
          .andExpect(status().isCreated());
    }
    String list = "/api/v1/patients?q=" + tag + "&sort=";
    assertThat(names(as("NURSE").get(list + "name,asc")))
        .containsExactly(tag + " Abhi", tag + " Bala", tag + " Charan");
    assertThat(names(as("NURSE").get(list + "name,desc")))
        .containsExactly(tag + " Charan", tag + " Bala", tag + " Abhi");
    assertThat(names(as("NURSE").get(list + "registered,desc")))
        .containsExactly(tag + " Bala", tag + " Abhi", tag + " Charan");
    for (String bad : List.of("full_name,asc", "name;DROP TABLE patients", "name,up", "name")) {
      as("NURSE")
          .get(list + java.net.URLEncoder.encode(bad, java.nio.charset.StandardCharsets.UTF_8))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
  }

  private static List<String> names(ResultActions result) throws Exception {
    return read(result.andExpect(status().isOk()), "$.rows[*].fullName");
  }

  @Test
  void aPageFarPastTheEndIsEmptyNotAnError() throws Exception {
    as("NURSE")
        .get("/api/v1/patients?page=2147483647")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows").isEmpty());
  }
}
