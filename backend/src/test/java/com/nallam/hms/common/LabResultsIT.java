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
  @Autowired com.nallam.hms.common.lab.application.LabRegister register;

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
    return bloodTest(admin, false, null);
  }

  private static int bloodTest(Person admin, boolean confidential, String notifiable)
      throws Exception {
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
    t.put("notifiable", notifiable);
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
    Visit v =
        paidAndCollected(reception, lab, patient(reception, "M", 30), bloodTest(admin, true, null));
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

  /** A visit whose only test is verified, with Hb 14 and the given smear. */
  private Visit released(Person reception, Person lab, Person doctor, int test, String smear)
      throws Exception {
    Visit v = paidAndCollected(reception, lab, patient(reception, "M", 40), test);
    lab.browser().post("/api/v1/lab/samples/receive", Map.of("code", v.sid() + "-1"));
    lab.browser()
        .put("/api/v1/lab/results/orders/" + v.item(), results(0, "14", smear, null))
        .andExpect(status().isOk());
    doctor
        .browser()
        .post("/api/v1/lab/results/orders/" + v.item() + "/verify", Map.of("version", 0))
        .andExpect(status().isOk());
    clock.advance(java.time.Duration.ofMinutes(5));
    return v;
  }

  private static void openShift(Person reception) throws Exception {
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
  }

  private static void refusedHandOver(Person p, Visit v, Map<String, Object> body, String code)
      throws Exception {
    p.browser()
        .post("/api/v1/lab/reports/visits/" + v.id() + "/handover", body)
        .andExpect(jsonPath("$.code").value(code));
  }

  private static Map<String, Object> handTo(String to, boolean counselled, boolean authorised) {
    return Map.of("to", to, "name", "Ravi", "counselled", counselled, "authorised", authorised);
  }

  @Test
  void aReleasedReportIsPrintedHandedOverAndChangedOnlyByAnAmendment() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    Person doctor = signatory();
    openShift(reception);
    Visit v = released(reception, lab, doctor, bloodTest(admin), "Normal");
    String report = "/api/v1/lab/reports/visits/" + v.id();
    String amend = "/api/v1/lab/results/orders/" + v.item() + "/amendments";

    reception
        .browser()
        .get(report)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.locked").value(false))
        .andExpect(jsonPath("$.copies").value(0))
        .andExpect(jsonPath("$.pending.length()").value(0))
        .andExpect(jsonPath("$.tests[0].rows[0].value").value("14"));
    reception.browser().post(report + "/printed", Map.of()).andExpect(status().isNoContent());
    reception.browser().get(report).andExpect(jsonPath("$.copies").value(1));

    int bill =
        jdbc.sql("SELECT bill_id FROM lab_visits WHERE id = :v")
            .param("v", v.id())
            .query(Integer.class)
            .single();
    jdbc.sql("UPDATE bills SET paid = paid - 50 WHERE id = :b").param("b", bill).update();
    refusedHandOver(reception, v, handTo("SELF", false, false), "BALANCE_DUE");
    jdbc.sql("UPDATE bills SET paid = paid + 50 WHERE id = :b").param("b", bill).update();
    reception
        .browser()
        .post(report + "/handover", handTo("ATTENDER", false, false))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.handedToName").value("Ravi"));
    refusedHandOver(reception, v, handTo("SELF", false, false), "HANDED_OVER");

    clock.advance(java.time.Duration.ofMinutes(5));
    lab.browser()
        .post(amend, results(1, "4", "Normal", "Typing error"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("NOT_SIGNATORY"));
    doctor
        .browser()
        .post(amend, results(1, "4", "Normal", " "))
        .andExpect(jsonPath("$.code").value("AMEND_REASON"));
    doctor
        .browser()
        .post(amend, results(1, "14", "Normal", "Nothing"))
        .andExpect(jsonPath("$.code").value("AMEND_NOTHING"));
    doctor
        .browser()
        .post(amend, results(0, "4", "Normal", "Old page"))
        .andExpect(jsonPath("$.code").value("CHANGED"));
    doctor
        .browser()
        .post(amend, results(1, "4", "Normal", "Typing error"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tests[0].callNeeded").value(true))
        .andExpect(jsonPath("$.tests[0].amendments[0].changes").value("Haemoglobin 14 → 4"));
    ResultActions now =
        lab.browser()
            .get(report)
            .andExpect(jsonPath("$.superseded").value(false))
            .andExpect(jsonPath("$.tests[0].rows[0].value").value("4"))
            .andExpect(jsonPath("$.tests[0].rows[0].amended").value(true));
    String at = read(now, "$.tests[0].amendments[0].at");
    lab.browser()
        .get(report + "?asOf=" + at)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.superseded").value(true))
        .andExpect(jsonPath("$.tests[0].amendments.length()").value(0))
        .andExpect(jsonPath("$.tests[0].rows[0].value").value("14"));

    List<Boolean> stale =
        read(
            reception.browser().get("/api/v1/lab/reports").andExpect(status().isOk()),
            "$[?(@.id == " + v.id() + " && @.status == 'READY')].amendedSinceHandover");
    assertThat(stale).containsExactly(true);
    reception
        .browser()
        .post(report + "/handover", handTo("SELF", false, false))
        .andExpect(status().isOk());
  }

  @Test
  void aConfidentialReportIsLockedOutsideTheLabAndHandedOverAfterCounselling() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    Person doctor = signatory();
    openShift(reception);
    Visit v = released(reception, lab, doctor, bloodTest(admin, true, null), "Normal");
    reception
        .browser()
        .get("/api/v1/lab/reports/visits/" + v.id())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.locked").value(true))
        .andExpect(jsonPath("$.patientName").doesNotExist())
        .andExpect(jsonPath("$.tests.length()").value(0));
    reception
        .browser()
        .post("/api/v1/lab/reports/visits/" + v.id() + "/printed", Map.of())
        .andExpect(status().isNotFound());
    refusedHandOver(reception, v, handTo("SELF", true, true), "LAB_HANDS_OVER");
    refusedHandOver(lab, v, handTo("SELF", false, false), "COUNSELLING");
    refusedHandOver(lab, v, handTo("ATTENDER", true, false), "AUTHORISATION");
    lab.browser()
        .post("/api/v1/lab/reports/visits/" + v.id() + "/handover", handTo("SELF", true, false))
        .andExpect(status().isOk());
    assertThat(
            jdbc.sql(
                    "SELECT COUNT(*) FROM audit_logs WHERE action = 'LAB_REPORT_VIEW_REFUSED'"
                        + " AND entity_id = :v")
                .param("v", Integer.toString(v.id()))
                .query(Long.class)
                .single())
        .isEqualTo(1L);
  }

  @Test
  void aPositiveNotifiableResultWaitsOnTheRegisterUntilThePortalIdIsRecorded() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    Person doctor = signatory();
    openShift(reception);
    int test = bloodTest(admin, false, "TB");
    Visit negative = released(reception, lab, doctor, test, "Normal");
    Visit positive = released(reception, lab, doctor, test, "Seen 1+");
    Visit corrected = released(reception, lab, doctor, test, "Seen 1+");
    String path = "/api/v1/lab/notifiables";
    reception.browser().get(path).andExpect(status().isForbidden());
    assertThat(cases(lab)).contains(positive.item(), corrected.item());
    assertThat(cases(lab)).doesNotContain(negative.item());

    doctor
        .browser()
        .post(
            "/api/v1/lab/results/orders/" + corrected.item() + "/amendments",
            results(1, "14", "Normal", "Wrong slide"))
        .andExpect(status().isOk());
    assertThat(cases(lab)).doesNotContain(corrected.item());

    clock.advance(java.time.Duration.ofHours(25));
    assertThat(register.tellOverdue()).isEqualTo(1);
    assertThat(register.tellOverdue()).isZero();
    lab = person("LAB"); // yesterday's sign-in has expired
    lab.browser()
        .post(path + "/" + positive.item() + "/reported", Map.of("portalRef", " "))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("PORTAL_ID"));
    List<String> done =
        read(
            lab.browser()
                .post(path + "/" + positive.item() + "/reported", Map.of("portalRef", "NIK-1"))
                .andExpect(status().isOk()),
            "$[?(@.orderItemId == " + positive.item() + ")].status");
    assertThat(done).containsExactly("REPORTED");
    lab.browser()
        .post(path + "/" + positive.item() + "/reported", Map.of("portalRef", "NIK-2"))
        .andExpect(jsonPath("$.code").value("NOT_PENDING"));
  }

  private static List<Integer> cases(Person lab) throws Exception {
    return read(
        lab.browser().get("/api/v1/lab/notifiables").andExpect(status().isOk()),
        "$[*].orderItemId");
  }

  @Test
  void theOwnerChangesTheLabRulesWithinTheirLimits() throws Exception {
    Person owner = person("SUPER_ADMIN");
    ResultActions all =
        owner
            .browser()
            .get("/api/v1/settings/lab")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(13));
    List<Integer> version = read(all, "$[?(@.key == 'lab.criticalEscalateMins')].version");
    owner
        .browser()
        .patch("/api/v1/settings/lab", change("lab.criticalEscalateMins", "0", version.getFirst()))
        .andExpect(status().isUnprocessableContent());
    owner
        .browser()
        .patch("/api/v1/settings/lab", change("lab.criticalEscalateMins", "20", version.getFirst()))
        .andExpect(status().isOk());
    owner
        .browser()
        .patch(
            "/api/v1/settings/lab",
            change("lab.criticalEscalateMins", "15", version.getFirst() + 1))
        .andExpect(status().isOk());
  }

  private static Map<String, Object> change(String key, String value, int version) {
    return Map.of("changes", List.of(Map.of("key", key, "value", value, "version", version)));
  }

  private static ResultActions whatsapp(Person p, Visit v, Map<String, Object> body)
      throws Exception {
    return p.browser().post("/api/v1/lab/reports/visits/" + v.id() + "/whatsapp", body);
  }

  private static List<String> desk(Person p, Visit v) throws Exception {
    return read(
        p.browser().get("/api/v1/lab/reports").andExpect(status().isOk()),
        "$[?(@.id == " + v.id() + ")].status");
  }

  @Test
  void aReadyReportIsAnnouncedOnWhatsappAndOldCopiesShowAfterAnAmendment() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    Person doctor = signatory();
    openShift(reception);
    int test = bloodTest(admin);
    Map<String, Object> toPatient = Map.of("kind", "REPORT");
    Map<String, Object> toDoctor =
        Map.of("kind", "DOCTOR", "toName", "Dr. Kumar", "mobile", "+91 98765 43210");

    Visit waiting = paidAndCollected(reception, lab, patient(reception, "M", 40), test);
    whatsapp(reception, waiting, toPatient).andExpect(jsonPath("$.code").value("REPORT_NOT_READY"));
    whatsapp(reception, waiting, Map.of("kind", "RECOLLECT"))
        .andExpect(jsonPath("$.code").value("NOTHING_TO_RECOLLECT"));
    lab.browser()
        .post(
            "/api/v1/lab/samples/reject", Map.of("code", waiting.sid() + "-1", "reason", "Clotted"))
        .andExpect(jsonPath("$.recollect").value(true));
    whatsapp(reception, waiting, Map.of("kind", "RECOLLECT"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.link").value(org.hamcrest.Matchers.containsString("new%20sample")));

    Visit v = released(reception, lab, doctor, test, "Normal");
    assertThat(desk(reception, v)).containsExactly("READY");
    whatsapp(reception, v, toPatient)
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.link")
                .value(
                    org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.startsWith("https://wa.me/916"),
                        org.hamcrest.Matchers.containsString(v.sid()),
                        org.hamcrest.Matchers.not(
                            org.hamcrest.Matchers.containsString("Haemoglobin")))))
        .andExpect(jsonPath("$.visit.sent[0].kind").value("READY"))
        .andExpect(jsonPath("$.visit.sent[0].old").value(false));
    assertThat(desk(reception, v)).containsExactly("SENT");
    whatsapp(reception, v, Map.of("kind", "DOCTOR", "toName", "Dr. Kumar", "mobile", "123"))
        .andExpect(jsonPath("$.code").value("BAD_MOBILE"));
    whatsapp(reception, v, toDoctor)
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.link")
                .value(org.hamcrest.Matchers.startsWith("https://wa.me/919876543210?text=Dear")));

    clock.advance(java.time.Duration.ofMinutes(5));
    doctor
        .browser()
        .post(
            "/api/v1/lab/results/orders/" + v.item() + "/amendments",
            results(1, "15", "Normal", "Typing error"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sent[0].old").value(true))
        .andExpect(jsonPath("$.sent[1].old").value(true));
    assertThat(desk(reception, v)).containsExactly("READY");
    clock.advance(java.time.Duration.ofMinutes(5));
    whatsapp(reception, v, toPatient)
        .andExpect(jsonPath("$.link").value(org.hamcrest.Matchers.containsString("corrected")))
        .andExpect(jsonPath("$.visit.sent[0].old").value(false))
        .andExpect(jsonPath("$.visit.sent[1].old").value(true));
    whatsapp(reception, v, toDoctor)
        .andExpect(jsonPath("$.link").value(org.hamcrest.Matchers.containsString("corrected")))
        .andExpect(jsonPath("$.visit.sent[1].old").value(false));

    jdbc.sql(
            "UPDATE patients SET whatsapp_consent = FALSE WHERE id ="
                + " (SELECT patient_id FROM lab_visits WHERE id = :v)")
        .param("v", v.id())
        .update();
    whatsapp(reception, v, toPatient).andExpect(jsonPath("$.code").value("NO_CONSENT"));
  }

  @Test
  void nothingAboutAConfidentialTestIsEverSent() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    Person doctor = signatory();
    openShift(reception);
    Visit v = released(reception, lab, doctor, bloodTest(admin, true, null), "Normal");
    for (Person p : List.of(reception, lab)) {
      whatsapp(p, v, Map.of("kind", "REPORT")).andExpect(jsonPath("$.code").value("NEVER_SENT"));
      whatsapp(p, v, Map.of("kind", "DOCTOR", "toName", "Dr. K", "mobile", "9876543210"))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("NEVER_SENT"));
    }
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM lab_deliveries WHERE lab_visit_id = :v")
                .param("v", v.id())
                .query(Long.class)
                .single())
        .isZero();
  }
}
