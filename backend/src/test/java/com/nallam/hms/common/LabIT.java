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
 * Phase 7 Lab, Part 1 (docs/modules/07-lab.md §12): the test list, the SID and the counter rules.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class LabIT {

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

  private long tariff(String name, String category, String rate) {
    String code = "S" + Long.toString(System.nanoTime(), 36).toUpperCase(java.util.Locale.ROOT);
    jdbc.sql(
            "INSERT INTO tariff (code, name, category, charge_group, rate) VALUES (:c, :n, :cat, 'SERVICE', :r)")
        .param("c", code.substring(0, Math.min(code.length(), 20)))
        .param("n", name)
        .param("cat", category)
        .param("r", new java.math.BigDecimal(rate))
        .update();
    return jdbc.sql("SELECT id FROM tariff WHERE name = :n ORDER BY id DESC LIMIT 1")
        .param("n", name)
        .query(Long.class)
        .single();
  }

  private long patient(Person reception) throws Exception {
    Map<String, Object> f = new HashMap<>();
    f.put("fullName", "Lab Patient");
    f.put("gender", "F");
    f.put("age", 28);
    f.put("mobile", "8" + String.format("%09d", Math.abs(System.nanoTime()) % 1_000_000_000L));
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

  private static void openShift(Person p) throws Exception {
    p.browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
  }

  private static Map<String, Object> line(long tariffId, Object qty, List<Long> requestItems) {
    Map<String, Object> l = new HashMap<>();
    l.put("tariffId", tariffId);
    l.put("qty", qty);
    if (requestItems != null) {
      l.put("requestItems", requestItems);
    }
    return l;
  }

  private static void approveAll(Person owner, int billId) throws Exception {
    ResultActions inbox = owner.browser().get("/api/v1/approvals").andExpect(status().isOk());
    List<Integer> ids = read(inbox, "$.items[?(@.refId == " + billId + ")].id");
    assertThat(ids).hasSize(1);
    owner
        .browser()
        .post("/api/v1/approvals/" + ids.getFirst() + "/approve", Map.of("version", 0))
        .andExpect(status().isNoContent());
  }

  private static Map<String, Object> row(String name, int low, int high) {
    Map<String, Object> r = new HashMap<>();
    r.put("name", name);
    r.put("kind", "NUM");
    r.put("unit", "mg/dL");
    r.put("low", low);
    r.put("high", high);
    return r;
  }

  private static Map<String, Object> form(String name, String sample, String tube, int hours) {
    Map<String, Object> t = new HashMap<>();
    String n = Long.toString(System.nanoTime(), 36).toUpperCase(java.util.Locale.ROOT);
    t.put("code", "L" + n.substring(Math.max(0, n.length() - 8)));
    t.put("name", name + " " + n);
    t.put("price", "350");
    t.put("department", "Biochemistry");
    t.put("sampleType", sample);
    t.put("container", tube);
    t.put("tatHours", hours);
    t.put("rxRequired", false);
    t.put("consentRequired", false);
    t.put("confidential", false);
    t.put("parameters", List.of(row("Glucose", 70, 100)));
    return t;
  }

  private static int add(Person admin, Map<String, Object> form) throws Exception {
    return read(
        admin.browser().post("/api/v1/lab/tests", form).andExpect(status().isCreated()), "$.id");
  }

  private static Map<String, Object> billFor(long patient, String requestedBy, Object... tests) {
    Map<String, Object> b = new HashMap<>();
    b.put("patientId", patient);
    b.put("requestedBy", requestedBy);
    b.put(
        "lines",
        java.util.Arrays.stream(tests).map(t -> line(((Number) t).longValue(), 1, null)).toList());
    return b;
  }

  private long count(String sql, Object value) {
    return jdbc.sql(sql).param("v", value).query(Long.class).single();
  }

  @Test
  void aTestIsAddedChangedWithAReasonStoppedAndOfferedAgain() throws Exception {
    Person admin = person("ADMIN");
    Person lab = person("LAB");
    Map<String, Object> form = form("Sugar", "Blood (Fluoride)", "FLUORIDE", 2);
    int id = add(admin, form);
    lab.browser().get("/api/v1/lab/tests/" + id).andExpect(status().isOk());
    lab.browser().post("/api/v1/lab/tests", form).andExpect(status().isForbidden());
    Map<String, Object> sameName = form("x", "Blood (Fluoride)", "FLUORIDE", 2);
    sameName.put("name", form.get("name").toString().toUpperCase(java.util.Locale.ROOT));
    admin
        .browser()
        .post("/api/v1/lab/tests", sameName)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NAME_TAKEN"));

    String path = "/api/v1/lab/tests/" + id;
    admin
        .browser()
        .put(path, Map.of("version", 1, "reason", "none", "test", form))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("NOTHING_CHANGED"));
    Map<String, Object> dearer = new HashMap<>(form);
    dearer.put("price", "400");
    admin
        .browser()
        .put(path, Map.of("version", 1, "reason", " ", "test", dearer))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("REASON"));
    admin
        .browser()
        .put(path, Map.of("version", 1, "reason", "New rate card", "test", dearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(2))
        .andExpect(jsonPath("$.test.price").value(400.0));
    admin
        .browser()
        .put(path, Map.of("version", 1, "reason", "Late save", "test", form))
        .andExpect(status().isConflict());
    lab.browser()
        .get(path + "/versions")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].changes[0]").value("Price ₹: 350 → 400"))
        .andExpect(jsonPath("$[0].reason").value("New rate card"));

    Person reception = person("RECEPTION");
    long patient = patient(reception);
    admin
        .browser()
        .post(path + "/stop", Map.of("version", 2, "reason", "Machine down"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false));
    reception
        .browser()
        .post("/api/v1/bills", billFor(patient, "PATIENT", id))
        .andExpect(status().isUnprocessableContent())
        .andExpect(
            jsonPath("$.message").value(org.hamcrest.Matchers.containsString("been stopped")));
    admin
        .browser()
        .post(path + "/restart", Map.of("version", 3, "reason", "Repaired"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(true));
    assertThat(
            count(
                "SELECT COUNT(*) FROM notifications WHERE type = 'LAB_TEST_CHANGED' AND ref_id = :v",
                Integer.toString(id)))
        .isGreaterThanOrEqualTo(4L);
    admin.browser().get("/api/v1/lab/tests/999999").andExpect(status().isNotFound());
  }

  @Test
  void aLabBillOpensOneSidWithATubePerContainerAndPaysAtOnce() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    openShift(reception);
    long patient = patient(reception);
    int cbc = add(admin, form("Count", "Blood (EDTA)", "EDTA", 4));
    int lft = add(admin, form("Liver", "Blood (Plain)", "PLAIN", 6));
    int hba1c = add(admin, form("HbA1c", "Blood (EDTA)", "EDTA", 3));

    Map<String, Object> b = billFor(patient, "PATIENT", cbc, lft, hba1c);
    b.put("payment", List.of(Map.of("mode", "CASH", "amount", "1050")));
    b.put("lab", Map.of("priority", "URGENT", "clinicalNotes", "Fasting 12 h"));
    ResultActions r =
        reception
            .browser()
            .post("/api/v1/bills", b)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PAID"))
            .andExpect(jsonPath("$.billNo").value(org.hamcrest.Matchers.startsWith("NH-LB-")))
            .andExpect(
                jsonPath("$.lab.token").value(org.hamcrest.Matchers.matchesPattern("L-\\d{3}")))
            .andExpect(jsonPath("$.lab.priority").value("URGENT"))
            .andExpect(jsonPath("$.lab.reportKeepDays").value(15))
            .andExpect(jsonPath("$.lab.tubes.length()").value(2))
            .andExpect(jsonPath("$.lab.tubes[0].tests.length()").value(2));
    String sid = read(r, "$.lab.sid");
    assertThat(sid).matches("\\d{8}");
    assertThat(LabIT.<String>read(r, "$.lab.tubes[1].code")).isEqualTo(sid + "-2");
    assertThat(java.time.LocalDateTime.parse(read(r, "$.lab.reportDueAt")))
        .isEqualTo(java.time.LocalDateTime.parse(read(r, "$.createdAt")).plusHours(6));
    assertThat(
            count(
                """
                SELECT COUNT(*) FROM lab_visits v JOIN lab_samples s ON s.lab_visit_id = v.id
                JOIN lab_sample_orders o ON o.sample_id = s.id
                JOIN order_items i ON i.id = o.order_item_id JOIN orders d ON d.id = i.order_id
                WHERE v.sid = :v AND i.status = 'PAID' AND d.priority = 'URGENT'
                """,
                sid))
        .isEqualTo(3L);

    long ecg = tariff("ECG lab " + System.nanoTime(), "INVESTIGATION", "300.00");
    reception
        .browser()
        .post("/api/v1/bills", billFor(patient, "PATIENT", cbc, ecg))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.billNo").value(org.hamcrest.Matchers.startsWith("NH-OPD-")))
        .andExpect(jsonPath("$.lab.tubes.length()").value(1));
    reception
        .browser()
        .post("/api/v1/bills", billFor(patient, "PATIENT", ecg))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.lab").doesNotExist());
  }

  @Test
  void guardedTestsNeedADoctorConsentAndAnOutsidePrescription() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    long patient = patient(reception);
    Map<String, Object> guarded = form("HIV", "Blood (Plain)", "PLAIN", 2);
    guarded.put("rxRequired", true);
    guarded.put("consentRequired", true);
    guarded.put("confidential", true);
    Map<String, Object> pregnancy = new HashMap<>(row("Glucose", 70, 100));
    Map<String, Object> range = new HashMap<>(row("x", 60, 95));
    range.put("label", "Pregnant");
    range.put("sex", "F");
    range.put("ageFromDays", 4380);
    range.put("pregnant", true);
    pregnancy.put("ranges", List.of(range));
    guarded.put("parameters", List.of(pregnancy));
    int hiv = add(admin, guarded);
    reception
        .browser()
        .get("/api/v1/bills/lab-tests?tariffIds=" + hiv)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].pregnancyRange").value(true))
        .andExpect(jsonPath("$[0].consentRequired").value(true));

    long billsBefore = count("SELECT COUNT(*) FROM bills WHERE patient_id = :v", patient);
    refused(reception, billFor(patient, "PATIENT", hiv), "NO_SELF_REQUEST");
    refused(reception, billFor(patient, "DOCTOR", hiv), "DOCTOR");
    Map<String, Object> outside = billFor(patient, "OUTSIDE", hiv);
    outside.put("outsideDoctor", "Dr Outside");
    refused(reception, outside, "PRESCRIPTION_NEEDED");

    byte[] pdf = "%PDF-1.4 test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    int file =
        read(
            reception
                .browser()
                .upload("/api/v1/lab/prescriptions?patientId=" + patient, "rx.pdf", pdf)
                .andExpect(status().isCreated()),
            "$.fileId");
    outside.put("lab", Map.of("prescriptionFileId", file));
    refused(reception, outside, "CONSENT");
    Map<String, Object> consent =
        Map.of("counsellor", "Sister Mary", "preTestDone", true, "signed", true);
    Map<String, Object> full =
        Map.of("prescriptionFileId", file, "consent", consent, "pregnant", true);
    Map<String, Object> someoneElse = new HashMap<>(outside);
    someoneElse.put("patientId", patient(reception));
    someoneElse.put("lab", full);
    refused(reception, someoneElse, "PRESCRIPTION_GONE");
    assertThat(count("SELECT COUNT(*) FROM bills WHERE patient_id = :v", patient))
        .as("a refused bill saves nothing")
        .isEqualTo(billsBefore);

    outside.put("lab", full);
    ResultActions r =
        reception
            .browser()
            .post("/api/v1/bills", outside)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.lab.consentGiven").value(true))
            .andExpect(jsonPath("$.lab.prescription").value(true))
            .andExpect(jsonPath("$.lab.pregnant").value(true));
    int visit = read(r, "$.lab.id");
    reception
        .browser()
        .get("/api/v1/lab/visits/" + visit + "/prescription")
        .andExpect(status().isOk());
    person("NURSE")
        .browser()
        .get("/api/v1/lab/visits/" + visit + "/prescription")
        .andExpect(status().isForbidden());
    reception
        .browser()
        .post("/api/v1/lab/visits/" + visit + "/consent", consent)
        .andExpect(status().isConflict());

    int billId = read(r, "$.id");
    reception
        .browser()
        .post(
            "/api/v1/bills/" + billId + "/cancel",
            Map.of("version", (int) read(r, "$.version"), "reason", "Changed mind"))
        .andExpect(status().isOk());
    approveAll(person("SUPER_ADMIN"), billId);
    reception
        .browser()
        .get("/api/v1/bills/" + billId)
        .andExpect(jsonPath("$.lab.status").value("CANCELLED"));
  }

  @Test
  void anEmergencyBillBecomesStatAndATestWithoutDetailsIsRefused() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    long patient = patient(reception);
    int cbc = add(admin, form("Count", "Blood (EDTA)", "EDTA", 4));
    int billId =
        read(
            reception
                .browser()
                .post("/api/v1/bills", billFor(patient, "PATIENT", cbc))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lab.priority").value("ROUTINE")),
            "$.id");
    reception
        .browser()
        .post(
            "/api/v1/bills/" + billId + "/credit",
            Map.of("type", "EMERGENCY", "reason", "Accident"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lab.priority").value("STAT"));

    String name = "Bare lab " + System.nanoTime();
    long bare = tariff(name, "LAB", "100.00");
    refused(reception, billFor(patient, "PATIENT", bare), "NOT_SET_UP");
    reception
        .browser()
        .get("/api/v1/bills/tariff?q=" + name.replace(' ', '+'))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
  }

  private static void refused(Person p, Map<String, Object> bill, String code) throws Exception {
    p.browser()
        .post("/api/v1/bills", bill)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value(code));
  }
}
