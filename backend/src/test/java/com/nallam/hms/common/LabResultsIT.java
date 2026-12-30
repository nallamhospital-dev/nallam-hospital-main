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
 * Lab Part 2, slice L2b (docs/modules/07-lab-part2.md §12: T8–T10, T45 part): receive, results with
 * flags and the frozen range, corrections with a reason, and rejection.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class LabResultsIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;
  @Autowired MutableClock clock;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;
  @Autowired com.nallam.hms.common.lab.application.LabVerification verification;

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

  private static <T> T read(ResultActions r, String path) throws Exception {
    return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
  }

  private long patient(Person reception, String gender, int age) throws Exception {
    Map<String, Object> f = new HashMap<>();
    f.put("fullName", "Results Patient");
    f.put("gender", gender);
    f.put("age", age);
    f.put("mobile", "6" + String.format("%09d", Math.abs(System.nanoTime()) % 1_000_000_000L));
    f.put("city", "Hosur");
    return ((Integer)
            read(
                reception
                    .browser()
                    .post("/api/v1/patients", Map.of("patient", f, "differentPerson", true))
                    .andExpect(status().isCreated()),
                "$.id"))
        .longValue();
  }

  /** CBC-like test: Hb with a child range and critical limits, plus a text row. */
  private static int bloodTest(Person admin) throws Exception {
    return bloodTest(admin, false);
  }

  private static int bloodTest(Person admin, boolean confidential) throws Exception {
    Map<String, Object> hb = new HashMap<>();
    hb.put("name", "Haemoglobin");
    hb.put("kind", "NUM");
    hb.put("unit", "g/dL");
    hb.put("low", 13);
    hb.put("high", 17);
    hb.put("critLow", 7);
    hb.put("critHigh", 20);
    Map<String, Object> child = new HashMap<>();
    child.put("label", "Child 1-12 y");
    child.put("sex", "ANY");
    child.put("ageFromDays", 365);
    child.put("ageToDays", 4380);
    child.put("pregnant", false);
    child.put("low", 11);
    child.put("high", 14);
    hb.put("ranges", List.of(child));
    Map<String, Object> look = new HashMap<>();
    look.put("name", "Smear");
    look.put("kind", "TEXT");
    look.put("expected", "Normal");
    Map<String, Object> t = new HashMap<>();
    String n = Long.toString(System.nanoTime(), 36).toUpperCase(java.util.Locale.ROOT);
    t.put("code", "R" + n.substring(Math.max(0, n.length() - 8)));
    t.put("name", "Blood picture " + n);
    t.put("price", "250");
    t.put("department", "Haematology");
    t.put("sampleType", "Blood (EDTA)");
    t.put("container", "EDTA");
    t.put("tatHours", 4);
    t.put("rxRequired", false);
    t.put("consentRequired", false);
    t.put("confidential", confidential);
    t.put("parameters", List.of(hb, look));
    return read(
        admin.browser().post("/api/v1/lab/tests", t).andExpect(status().isCreated()), "$.id");
  }

  private record Visit(int id, String sid, int item) {}

  private Visit paidAndCollected(Person reception, Person lab, long patient, int test)
      throws Exception {
    ResultActions billed =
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
                    List.of(Map.of("tariffId", test, "qty", 1)),
                    "payment",
                    List.of(Map.of("mode", "CASH", "amount", "250"))))
            .andExpect(status().isCreated());
    String sid = read(billed, "$.lab.sid");
    int id =
        jdbc.sql("SELECT id FROM lab_visits WHERE sid = :s")
            .param("s", sid)
            .query(Integer.class)
            .single();
    lab.browser()
        .post("/api/v1/lab/desk/visits/" + id + "/collect", Map.of("code", sid + "-1"))
        .andExpect(status().isOk());
    int item =
        read(
            lab.browser().get("/api/v1/lab/results/visits/" + id).andExpect(status().isOk()),
            "$.tests[0].orderItemId");
    return new Visit(id, sid, item);
  }

  private static Map<String, Object> results(int version, String hb, String smear, String reason) {
    Map<String, Object> b = new HashMap<>();
    b.put("version", version);
    Map<String, String> values = new HashMap<>();
    values.put("Haemoglobin", hb);
    if (smear != null) {
      values.put("Smear", smear);
    }
    b.put("values", values);
    if (reason != null) {
      b.put("reason", reason);
    }
    return b;
  }

  @Test
  void resultsNeedAReceivedTubeGetFlagsAndKeepCorrections() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    int test = bloodTest(admin);
    Visit v = paidAndCollected(reception, lab, patient(reception, "M", 40), test);
    String put = "/api/v1/lab/results/orders/" + v.item();

    lab.browser()
        .put(put, results(0, "14", "Normal", null))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NOT_RECEIVED"));
    reception
        .browser()
        .post("/api/v1/lab/samples/receive", Map.of("code", v.sid() + "-1"))
        .andExpect(status().isForbidden());
    lab.browser()
        .post("/api/v1/lab/samples/receive", Map.of("code", v.sid() + "-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].received").value(true))
        .andExpect(jsonPath("$.tests[0].rows[0].range").value("13 – 17"));
    List<Integer> toEnter =
        read(
            lab.browser().get("/api/v1/lab/worklist"),
            "$.results[?(@.sid == '" + v.sid() + "')].id");
    assertThat(toEnter).containsExactly(v.id());

    lab.browser()
        .put(put, results(0, "14", null, null))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("RESULT_MISSING"));
    lab.browser()
        .put(put, results(0, "6.5", "Clumped", null))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].status").value("RESULTED"))
        .andExpect(jsonPath("$.tests[0].critical").value(true))
        .andExpect(jsonPath("$.tests[0].rows[0].flag").value("LL"))
        .andExpect(jsonPath("$.tests[0].rows[1].flag").value("A"));
    assertThat(
            jdbc.sql(
                    "SELECT COUNT(*) FROM notifications WHERE type = 'LAB_CRITICAL' AND ref_id = :v")
                .param("v", Integer.toString(v.id()))
                .query(Long.class)
                .single())
        .isEqualTo(1L);
    lab.browser().put(put, results(0, "6.5", "Clumped", null)).andExpect(status().isOk());
    lab.browser()
        .put(put, results(0, "8.5", "Clumped", " "))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("REASON"));
    lab.browser()
        .put(put, results(0, "8.5", "Clumped", "Typing error"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].rows[0].flag").value("L"))
        .andExpect(jsonPath("$.tests[0].critical").value(false))
        .andExpect(jsonPath("$.tests[0].corrections[0].from").value("6.5"))
        .andExpect(jsonPath("$.tests[0].corrections[0].to").value("8.5"))
        .andExpect(jsonPath("$.tests[0].corrections[0].reason").value("Typing error"));
    lab.browser()
        .put(put, results(0, "9", "Clumped", "Late save"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CHANGED"));
    lab.browser()
        .put("/api/v1/lab/results/visits/" + v.id() + "/pregnancy", Map.of("pregnant", true))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("PREGNANCY_SEX"));
  }

  @Test
  void aChildGetsTheChildRangeAndARejectedTubeIsDrawnAgain() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    int test = bloodTest(admin);
    Visit v = paidAndCollected(reception, lab, patient(reception, "F", 4), test);
    lab.browser()
        .post("/api/v1/lab/samples/receive", Map.of("code", v.sid() + "-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].rows[0].range").value("11 – 14 (Child 1-12 y)"));
    lab.browser()
        .put("/api/v1/lab/results/orders/" + v.item(), results(0, "11.6", "Normal", null))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].rows[0].flag").value(""));

    lab.browser()
        .post("/api/v1/lab/samples/reject", Map.of("code", v.sid() + "-1", "reason", " "))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("REJECT_REASON"));
    lab.browser()
        .post("/api/v1/lab/samples/reject", Map.of("code", v.sid() + "-1", "reason", "Haemolysed"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].status").value("READY"))
        .andExpect(jsonPath("$.tests[0].collected").value(false))
        .andExpect(jsonPath("$.tests[0].rows[0].value").doesNotExist());
    List<Integer> again =
        read(
            lab.browser().get("/api/v1/lab/worklist"),
            "$.collect[?(@.sid == '" + v.sid() + "')].id");
    assertThat(again).containsExactly(v.id());
    lab.browser()
        .get("/api/v1/lab/desk/visits/" + v.id())
        .andExpect(jsonPath("$.tokenStatus").value("WAITING"));
    assertThat(
            jdbc.sql(
                    "SELECT COUNT(*) FROM notifications WHERE type = 'LAB_SAMPLE_REJECTED'"
                        + " AND ref_id = :v")
                .param("v", Integer.toString(v.id()))
                .query(Long.class)
                .single())
        .isEqualTo(1L);
    lab.browser()
        .post("/api/v1/lab/samples/receive", Map.of("code", v.sid() + "-1"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NOT_COLLECTED"));
  }

  @Test
  void aConfidentialResultStaysInTheLabAndABillWithResultsCannotBeCancelled() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    Visit v = paidAndCollected(reception, lab, patient(reception, "M", 30), bloodTest(admin, true));
    lab.browser()
        .post("/api/v1/lab/samples/receive", Map.of("code", v.sid() + "-1"))
        .andExpect(status().isOk());
    lab.browser()
        .put("/api/v1/lab/results/orders/" + v.item(), results(0, "6.1", "Clumped", null))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].rows[0].value").value("6.1"));
    reception
        .browser()
        .get("/api/v1/lab/results/visits/" + v.id())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].hidden").value(true))
        .andExpect(jsonPath("$.tests[0].critical").value(false))
        .andExpect(jsonPath("$.tests[0].rows.length()").value(0));
    assertThat(
            jdbc.sql(
                    "SELECT details FROM audit_logs WHERE action = 'LAB_RESULTS_ENTERED'"
                        + " AND entity_id = :i")
                .param("i", Integer.toString(v.item()))
                .query(String.class)
                .single())
        .doesNotContain("6.1")
        .contains("confidential");

    int bill =
        jdbc.sql("SELECT bill_id FROM lab_visits WHERE id = :v")
            .param("v", v.id())
            .query(Integer.class)
            .single();
    int version =
        read(
            reception.browser().get("/api/v1/bills/" + bill).andExpect(status().isOk()),
            "$.version");
    reception
        .browser()
        .post(
            "/api/v1/bills/" + bill + "/cancel",
            Map.of("version", version, "reason", "Changed mind"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("LAB_RESULTED"));
  }

  private Person signatory() throws Exception {
    Person p = person("LAB");
    jdbc.sql(
            "UPDATE users SET signatory = TRUE, qualification = 'MD (Pathology)',"
                + " council_reg_no = 'TNMC 61234' WHERE id = :id")
        .param("id", p.user().getId())
        .update();
    return p;
  }

  private long notices(String type, int visit) {
    return jdbc.sql("SELECT COUNT(*) FROM notifications WHERE type = :t AND ref_id = :v")
        .param("t", type)
        .param("v", Integer.toString(visit))
        .query(Long.class)
        .single();
  }

  private static Map<String, Object> call(String outcome, boolean readBack) {
    return Map.of(
        "toName", "Dr. Rao", "toRole", "DOCTOR", "outcome", outcome, "readBack", readBack);
  }

  /** The Phase 7 "done when": a billed test goes from sample to a verified report. */
  @Test
  void aCriticalResultIsPhonedThenSignedByAnotherDoctorAndGetsAReportNumber() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    Person doctor = signatory();
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    int test = bloodTest(admin);
    Visit v = paidAndCollected(reception, lab, patient(reception, "M", 50), test);
    String order = "/api/v1/lab/results/orders/" + v.item();
    lab.browser().post("/api/v1/lab/samples/receive", Map.of("code", v.sid() + "-1"));
    doctor
        .browser()
        .post(order + "/verify", Map.of("version", 0))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NOT_ENTERED"));
    lab.browser()
        .put(order, results(0, "6.2", "Normal", null))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].callNeeded").value(true))
        .andExpect(jsonPath("$.tests[0].block").value("NOT_SIGNATORY"));
    assertThat(notices("LAB_TO_SIGN", v.id())).isGreaterThanOrEqualTo(1L);
    List<Integer> queue =
        read(
            doctor.browser().get("/api/v1/lab/worklist"),
            "$.verify[?(@.sid == '" + v.sid() + "' && @.critical == true)].id");
    assertThat(queue).containsExactly(v.id());

    lab.browser()
        .post(order + "/verify", Map.of("version", 0))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("NOT_SIGNATORY"));
    doctor
        .browser()
        .post(order + "/verify", Map.of("version", 0))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CALL_NEEDED"));

    verification.escalate();
    assertThat(notices("LAB_CRITICAL_NOT_INFORMED", v.id())).isZero();
    clock.advance(java.time.Duration.ofMinutes(16));
    verification.escalate();
    verification.escalate();
    assertThat(notices("LAB_CRITICAL_NOT_INFORMED", v.id())).isEqualTo(1L);

    lab.browser()
        .post(order + "/critical-calls", call("INFORMED", false))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("READ_BACK"));
    lab.browser()
        .post(order + "/critical-calls", call("NOT_REACHABLE", false))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].callNeeded").value(true))
        .andExpect(jsonPath("$.tests[0].calls.length()").value(1));
    lab.browser()
        .post(order + "/critical-calls", call("INFORMED", true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].callNeeded").value(false))
        .andExpect(jsonPath("$.tests[0].calls[1].values").value("Haemoglobin 6.2"));

    lab.browser()
        .put(order, results(0, "6.0", "Normal", "Read again"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].callNeeded").value(true));
    clock.advance(java.time.Duration.ofMinutes(1));
    lab.browser().post(order + "/critical-calls", call("INFORMED", true));
    doctor
        .browser()
        .post(order + "/verify", Map.of("version", 0))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CHANGED"));
    ResultActions signed =
        doctor
            .browser()
            .post(order + "/verify", Map.of("version", 1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.tests[0].status").value("COMPLETED"))
            .andExpect(
                jsonPath("$.tests[0].signer")
                    .value(org.hamcrest.Matchers.containsString("Reg. No. TNMC 61234")));
    assertThat(LabResultsIT.<String>read(signed, "$.tests[0].reportNo"))
        .matches("LR-\\d{4}-\\d{5}");
    assertThat(notices("LAB_REPORT_READY", v.id())).isEqualTo(1L);

    lab.browser()
        .put(order, results(2, "7", "Normal", "Late change"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("RELEASED"));
    lab.browser()
        .post("/api/v1/lab/samples/reject", Map.of("code", v.sid() + "-1", "reason", "Clotted"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("RELEASED"));
  }

  @Test
  void aDoctorWhoEnteredTheResultsCannotVerifyThem() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person doctor = signatory();
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    Visit v = paidAndCollected(reception, doctor, patient(reception, "M", 50), bloodTest(admin));
    String order = "/api/v1/lab/results/orders/" + v.item();
    doctor.browser().post("/api/v1/lab/samples/receive", Map.of("code", v.sid() + "-1"));
    doctor.browser().put(order, results(0, "14", "Normal", null)).andExpect(status().isOk());
    doctor
        .browser()
        .post(order + "/verify", Map.of("version", 0))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OWN_ENTRY"));
  }
}
