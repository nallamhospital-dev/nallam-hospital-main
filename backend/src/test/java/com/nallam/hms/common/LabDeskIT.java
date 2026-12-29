package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 * Lab Part 2, slice L2a (docs/modules/07-lab-part2.md §12: T5–T7, T17, T18, T26): calling a token,
 * drawing tubes by scan behind the payment gate, and the waiting-room screen.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class LabDeskIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;
  @Autowired MutableClock clock;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;

  private record Person(UserAccount user, Browser browser) {}

  private Person person(String role) throws Exception {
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
    return new Person(user, browser);
  }

  private long patient(Person reception) throws Exception {
    Map<String, Object> f = new HashMap<>();
    f.put("fullName", "Desk Patient");
    f.put("gender", "M");
    f.put("age", 41);
    f.put("mobile", "7" + String.format("%09d", Math.abs(System.nanoTime()) % 1_000_000_000L));
    f.put("city", "Hosur");
    ResultActions r =
        reception
            .browser()
            .post("/api/v1/patients", Map.of("patient", f, "differentPerson", true))
            .andExpect(status().isCreated());
    return ((Integer) read(r, "$.id")).longValue();
  }

  private static <T> T read(ResultActions r, String path) throws Exception {
    return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
  }

  private static Map<String, Object> form(String name, String sample, String tube) {
    Map<String, Object> row = new HashMap<>();
    row.put("name", "Value");
    row.put("kind", "NUM");
    row.put("unit", "g/dL");
    row.put("low", 10);
    row.put("high", 20);
    Map<String, Object> t = new HashMap<>();
    String n = Long.toString(System.nanoTime(), 36).toUpperCase(java.util.Locale.ROOT);
    t.put("code", "D" + n.substring(Math.max(0, n.length() - 8)));
    t.put("name", name + " " + n);
    t.put("price", "200");
    t.put("department", "Haematology");
    t.put("sampleType", sample);
    t.put("container", tube);
    t.put("tatHours", 4);
    t.put("rxRequired", false);
    t.put("consentRequired", false);
    t.put("confidential", false);
    t.put("parameters", List.of(row));
    return t;
  }

  private static int add(Person admin, Map<String, Object> form) throws Exception {
    return read(
        admin.browser().post("/api/v1/lab/tests", form).andExpect(status().isCreated()), "$.id");
  }

  private static Map<String, Object> bill(long patient, int... tests) {
    Map<String, Object> b = new HashMap<>();
    b.put("patientId", patient);
    b.put("requestedBy", "PATIENT");
    b.put(
        "lines",
        java.util.Arrays.stream(tests)
            .mapToObj(t -> (Object) Map.of("tariffId", t, "qty", 1))
            .toList());
    return b;
  }

  private static ResultActions worklist(Person p) throws Exception {
    return p.browser().get("/api/v1/lab/worklist").andExpect(status().isOk());
  }

  private static int visitOf(Person p, String list, String sid) throws Exception {
    List<Integer> ids = read(worklist(p), "$." + list + "[?(@.sid == '" + sid + "')].id");
    assertThat(ids).as(sid + " in " + list).hasSize(1);
    return ids.getFirst();
  }

  private static boolean in(Person p, String list, String sid) throws Exception {
    List<Object> ids = read(worklist(p), "$." + list + "[?(@.sid == '" + sid + "')].id");
    return !ids.isEmpty();
  }

  @Test
  void aPaidVisitIsCalledAndItsTubesAreDrawnByScan() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    long patient = patient(reception);
    int cbc = add(admin, form("Blood count", "Blood (EDTA)", "EDTA"));
    int crp = add(admin, form("CRP", "Blood (Plain)", "PLAIN"));
    Map<String, Object> b = bill(patient, cbc, crp);
    b.put("payment", List.of(Map.of("mode", "CASH", "amount", "400")));
    ResultActions billed =
        reception.browser().post("/api/v1/bills", b).andExpect(status().isCreated());
    String sid = read(billed, "$.lab.sid");
    String token = read(billed, "$.lab.token");

    int other =
        read(
            reception
                .browser()
                .post(
                    "/api/v1/bills",
                    Map.of(
                        "patientId",
                        patient,
                        "requestedBy",
                        "PATIENT",
                        "lines",
                        List.of(Map.of("tariffId", cbc, "qty", 1)),
                        "payment",
                        List.of(Map.of("mode", "CASH", "amount", "200"))))
                .andExpect(status().isCreated()),
            "$.id");
    String otherTube =
        jdbc.sql(
                "SELECT s.tube_code FROM lab_samples s JOIN lab_visits v ON v.id = s.lab_visit_id"
                    + " WHERE v.bill_id = :b")
            .param("b", other)
            .query(String.class)
            .single();

    int id = visitOf(lab, "collect", sid);
    String path = "/api/v1/lab/desk/visits/" + id;
    lab.browser()
        .get(path)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.gate").value("Paid"))
        .andExpect(jsonPath("$.type").value("SELF"))
        .andExpect(jsonPath("$.tubes.length()").value(2));

    reception
        .browser()
        .post(path + "/call", Map.of("version", 0))
        .andExpect(status().isForbidden());
    lab.browser()
        .post(path + "/call", Map.of("version", 0))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tokenStatus").value("CALLED"));
    lab.browser()
        .post(path + "/call", Map.of("version", 0))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CHANGED"));
    ResultActions screen =
        lab.browser()
            .get("/api/v1/lab/display")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nowCalling").value(token));
    assertThat(LabDeskIT.<List<String>>read(screen, "$.next[*].token")).doesNotContain(token);

    lab.browser()
        .post(path + "/collect", Map.of("code", otherTube))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("WRONG_LABEL"));
    lab.browser()
        .post(path + "/collect", Map.of("code", sid + "-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tubes[0].collectedAt").isNotEmpty())
        .andExpect(jsonPath("$.tokenStatus").value("CALLED"));
    lab.browser()
        .post(path + "/collect", Map.of("code", " " + sid + "-1 "))
        .andExpect(status().isOk());
    lab.browser()
        .post(path + "/collect", Map.of("code", sid + "-2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tokenStatus").value("DONE"))
        .andExpect(jsonPath("$.stage").value("RECEIVE"));

    assertThat(in(lab, "collect", sid)).isFalse();
    assertThat(in(lab, "receive", sid)).isTrue();
    lab.browser()
        .get("/api/v1/lab/display")
        .andExpect(jsonPath("$.nowCalling").value(org.hamcrest.Matchers.not(token)));
    assertThat(
            jdbc.sql(
                    "SELECT COUNT(*) FROM audit_logs WHERE entity = 'LAB_VISIT' AND entity_id = :v"
                        + " AND action = 'LAB_TUBE_COLLECTED'")
                .param("v", Integer.toString(id))
                .query(Long.class)
                .single())
        .isEqualTo(2L);
  }

  @Test
  void anUnpaidVisitWaitsForPaymentAndAnEmergencyIsDrawnInCasualty() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    long patient = patient(reception);
    int cbc = add(admin, form("Blood count", "Blood (EDTA)", "EDTA"));

    ResultActions unpaid =
        reception
            .browser()
            .post("/api/v1/bills", bill(patient, cbc))
            .andExpect(status().isCreated());
    int billId = read(unpaid, "$.id");
    String sid = read(unpaid, "$.lab.sid");
    int id = visitOf(lab, "hold", sid);
    assertThat(in(lab, "collect", sid)).isFalse();
    String path = "/api/v1/lab/desk/visits/" + id;
    lab.browser()
        .post(path + "/collect", Map.of("code", sid + "-1"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NOT_CLEARED"))
        .andExpect(
            jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Payment pending")));
    lab.browser()
        .post(path + "/call", Map.of("version", 0))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NOT_CLEARED"));

    reception
        .browser()
        .post(
            "/api/v1/bills/" + billId + "/payments",
            Map.of("payment", List.of(Map.of("mode", "CASH", "amount", "200"))))
        .andExpect(status().isOk());
    assertThat(in(lab, "collect", sid)).isTrue();
    assertThat(in(lab, "hold", sid)).isFalse();

    ResultActions emergency =
        reception
            .browser()
            .post("/api/v1/bills", bill(patient, cbc))
            .andExpect(status().isCreated());
    int emergencyBill = read(emergency, "$.id");
    String emergencySid = read(emergency, "$.lab.sid");
    reception
        .browser()
        .post(
            "/api/v1/bills/" + emergencyBill + "/credit",
            Map.of("type", "EMERGENCY", "reason", "Accident"))
        .andExpect(status().isOk());
    int casualty = visitOf(lab, "collect", emergencySid);
    lab.browser()
        .get("/api/v1/lab/desk/visits/" + casualty)
        .andExpect(jsonPath("$.type").value("CAS"))
        .andExpect(jsonPath("$.point").value("CASUALTY"))
        .andExpect(jsonPath("$.priority").value("STAT"))
        .andExpect(jsonPath("$.gate").value("Emergency"));
    lab.browser()
        .post("/api/v1/lab/desk/visits/" + casualty + "/call", Map.of("version", 0))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NO_CALL"));
    String emergencyToken = read(emergency, "$.lab.token");
    ResultActions board = lab.browser().get("/api/v1/lab/display").andExpect(status().isOk());
    assertThat(LabDeskIT.<List<String>>read(board, "$.next[*].token"))
        .doesNotContain(emergencyToken);
    assertThat(LabDeskIT.<String>read(board, "$.nowCalling")).isNotEqualTo(emergencyToken);
    lab.browser()
        .post(
            "/api/v1/lab/desk/visits/" + casualty + "/collect", Map.of("code", emergencySid + "-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stage").value("RECEIVE"));
  }
}
