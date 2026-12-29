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
import java.time.LocalDate;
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
 * Phase 7 Services "done when" (docs/modules/07-services.md, D-056): requested → billed → paid →
 * completed, with the counter refused until the bill clears.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ServicesIT {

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
    f.put("fullName", "Services Patient");
    f.put("gender", "F");
    f.put("age", 52);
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

  private static int bill(Person reception, long patient, List<Map<String, Object>> lines)
      throws Exception {
    ResultActions r =
        reception
            .browser()
            .post(
                "/api/v1/bills",
                Map.of("patientId", patient, "requestedBy", "PATIENT", "lines", lines))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("UNPAID"));
    return read(r, "$.id");
  }

  private static List<Map<String, Object>> onBill(Person counter, int billId) throws Exception {
    ResultActions r =
        counter.browser().get("/api/v1/orders/service-worklist").andExpect(status().isOk());
    return read(r, "$[?(@.billId == " + billId + ")]");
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

  @Test
  void anAdvisedServiceIsBilledOncePaidThenDoneAndTheBillCanNoLongerBeCancelled() throws Exception {
    Person counter = person("SERVICE_COUNTER");
    Person reception = person("RECEPTION");
    Person owner = person("SUPER_ADMIN");
    long patientId = patient(reception);
    long ecg = tariff("ECG svc " + System.nanoTime(), "INVESTIGATION", "300.00");
    long inj = tariff("Injection svc " + System.nanoTime(), "PROCEDURE", "100.00");
    long cbc = tariff("CBC svc " + System.nanoTime(), "LAB", "250.00");
    jdbc.sql(
            """
            INSERT INTO lab_tests (tariff_id, department, sample_type, container, tat_hours, updated_at)
            VALUES (:id, 'Haematology', 'Blood (EDTA)', 'EDTA', 4, NOW(3))
            """)
        .param("id", cbc)
        .update();
    openShift(reception);

    counter
        .browser()
        .post(
            "/api/v1/orders/requests",
            Map.of("patientId", patientId, "lines", List.of(Map.of("tariffId", ecg, "qty", 1))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.items").value(1));
    ResultActions advised =
        reception
            .browser()
            .get("/api/v1/orders/advised?patientId=" + patientId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].access").value("Not billed"));
    long requestId = ((Integer) read(advised, "$[0].id")).longValue();

    int billId =
        bill(
            reception,
            patientId,
            List.of(line(ecg, 1, List.of(requestId)), line(inj, 2, null), line(cbc, 1, null)));
    reception
        .browser()
        .get("/api/v1/orders/advised?patientId=" + patientId)
        .andExpect(jsonPath("$.length()").value(0));
    assertThat(
            jdbc.sql(
                    """
                    SELECT COUNT(*) FROM order_items i JOIN bill_lines l ON l.id = i.bill_line_id
                    WHERE l.bill_id = :b AND i.status = 'BILLED'
                    """)
                .param("b", billId)
                .query(Long.class)
                .single())
        .as("ECG (reused) + 2 injections + 1 lab test, one item per unit")
        .isEqualTo(4L);

    List<Map<String, Object>> held = onBill(counter, billId);
    assertThat(held).hasSize(3).allSatisfy(i -> assertThat(i.get("ready")).isEqualTo(false));
    assertThat(held).extracting(i -> i.get("access")).containsOnly("Payment pending");
    Object ecgItem = requestId;
    counter
        .browser()
        .post("/api/v1/orders/items/" + ecgItem + "/complete", Map.of("notes", "too early"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NOT_READY"));
    reception
        .browser()
        .post(
            "/api/v1/bills",
            Map.of(
                "patientId",
                patientId,
                "requestedBy",
                "PATIENT",
                "lines",
                List.of(line(ecg, 1, List.of(requestId)))))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("REQUEST_GONE"));

    reception
        .browser()
        .post(
            "/api/v1/bills/" + billId + "/payments",
            Map.of("payment", List.of(Map.of("mode", "CASH", "amount", "750"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PAID"));
    assertThat(onBill(counter, billId))
        .hasSize(3)
        .allSatisfy(i -> assertThat(i.get("access")).isEqualTo("Paid"));

    counter
        .browser()
        .post(
            "/api/v1/orders/items/" + ecgItem + "/complete", Map.of("notes", "Normal sinus rhythm"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("COMPLETED"))
        .andExpect(jsonPath("$.access").value("Done"))
        .andExpect(jsonPath("$.notes").value("Normal sinus rhythm"));
    counter
        .browser()
        .post("/api/v1/orders/items/" + ecgItem + "/complete", Map.of())
        .andExpect(status().isConflict());

    ResultActions fresh = reception.browser().get("/api/v1/bills/" + billId);
    int version = read(fresh, "$.version");
    reception
        .browser()
        .post(
            "/api/v1/bills/" + billId + "/cancel",
            Map.of("version", version, "reason", "Patient left"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SERVICE_DONE"));

    String today = LocalDate.now(clock).toString();
    ResultActions recon =
        owner
            .browser()
            .get("/api/v1/orders/reconciliation?from=" + today + "&to=" + today)
            .andExpect(status().isOk());
    List<Integer> investigationDone =
        read(recon, "$.rows[?(@.category == 'INVESTIGATION')].completed");
    assertThat(investigationDone).isNotEmpty();
    owner.browser().get("/api/v1/audit-logs/chain").andExpect(jsonPath("$.verified").value(true));
  }

  @Test
  void creditWaitsForTheOwnerAndAnApprovedCancellationCancelsTheWork() throws Exception {
    Person counter = person("SERVICE_COUNTER");
    Person reception = person("RECEPTION");
    Person owner = person("SUPER_ADMIN");
    long patientId = patient(reception);
    long neb = tariff("Nebulization svc " + System.nanoTime(), "NURSING_SERVICE", "150.00");

    int credited = bill(reception, patientId, List.of(line(neb, 1, null)));
    reception
        .browser()
        .post(
            "/api/v1/bills/" + credited + "/credit",
            Map.of("type", "CREDIT", "reason", "Known patient, pays Friday"))
        .andExpect(status().isOk());
    assertThat(onBill(counter, credited))
        .singleElement()
        .satisfies(i -> assertThat(i.get("access")).isEqualTo("Credit awaiting owner"));
    approveAll(owner, credited);
    assertThat(onBill(counter, credited))
        .singleElement()
        .satisfies(
            i -> {
              assertThat(i.get("access")).isEqualTo("Credit approved");
              assertThat(i.get("ready")).isEqualTo(true);
            });

    int cancelled = bill(reception, patientId, List.of(line(neb, 2, null)));
    ResultActions fresh = reception.browser().get("/api/v1/bills/" + cancelled);
    reception
        .browser()
        .post(
            "/api/v1/bills/" + cancelled + "/cancel",
            Map.of("version", (int) read(fresh, "$.version"), "reason", "Doctor changed plan"))
        .andExpect(status().isOk());
    assertThat(onBill(counter, cancelled))
        .hasSize(2)
        .allSatisfy(i -> assertThat(i.get("access")).isEqualTo("Bill being cancelled"));
    approveAll(owner, cancelled);
    assertThat(onBill(counter, cancelled)).isEmpty();
    assertThat(
            jdbc.sql(
                    """
                    SELECT COUNT(*) FROM order_items i JOIN bill_lines l ON l.id = i.bill_line_id
                    WHERE l.bill_id = :b AND i.status = 'CANCELLED'
                    """)
                .param("b", cancelled)
                .query(Long.class)
                .single())
        .isEqualTo(2L);
  }

  @Test
  void aRequestIsWithdrawnOnlyWithAReasonAndOnlyOnce() throws Exception {
    Person counter = person("SERVICE_COUNTER");
    Person reception = person("RECEPTION");
    long patientId = patient(reception);
    long dressing = tariff("Dressing svc " + System.nanoTime(), "PROCEDURE", "200.00");
    counter
        .browser()
        .post(
            "/api/v1/orders/requests",
            Map.of(
                "patientId", patientId, "lines", List.of(Map.of("tariffId", dressing, "qty", 1))))
        .andExpect(status().isCreated());
    ResultActions advised =
        reception.browser().get("/api/v1/orders/advised?patientId=" + patientId);
    int id = read(advised, "$[0].id");

    counter
        .browser()
        .post("/api/v1/orders/items/" + id + "/withdraw", Map.of("reason", " "))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("WITHDRAW_REASON"));
    counter
        .browser()
        .post("/api/v1/orders/items/" + id + "/withdraw", Map.of("reason", "Doctor cancelled"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(jsonPath("$.notes").value("Doctor cancelled"));
    counter
        .browser()
        .post("/api/v1/orders/items/" + id + "/withdraw", Map.of("reason", "again"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NOT_WITHDRAWABLE"));
  }

  /** A doctor in the master; {@code active} false hides it from the Doctor field. */
  private long doctor(String name, boolean active) {
    String dep = Long.toString(System.nanoTime(), 36).toUpperCase(java.util.Locale.ROOT);
    dep = dep.substring(dep.length() - 4);
    jdbc.sql("INSERT INTO departments (code, name) VALUES (:c, :n)")
        .param("c", dep)
        .param("n", "Dept " + dep)
        .update();
    long fee = tariff("Fee " + name, "CONSULTATION", "300.00");
    jdbc.sql(
            """
            INSERT INTO doctors (department_id, name, fee_new_tariff_id, fee_revisit_tariff_id,
              ip_visit_tariff_id, active)
            SELECT id, :n, :f, :f, :f, :a FROM departments WHERE code = :c
            """)
        .param("n", name)
        .param("f", fee)
        .param("a", active)
        .param("c", dep)
        .update();
    return jdbc.sql("SELECT id FROM doctors WHERE name = :n")
        .param("n", name)
        .query(Long.class)
        .single();
  }

  @Test
  void aRequestNamesTheAdvisingDoctorFromTheMaster() throws Exception {
    Person counter = person("SERVICE_COUNTER");
    Person reception = person("RECEPTION");
    long patientId = patient(reception);
    long ecg = tariff("ECG doc " + System.nanoTime(), "INVESTIGATION", "300.00");
    String name = "Dr Advising " + System.nanoTime();
    long doctorId = doctor(name, true);
    String retired = "Dr Retired " + System.nanoTime();
    doctor(retired, false);

    String list =
        counter
            .browser()
            .get("/api/v1/orders/advising-doctors")
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(list).contains(name).doesNotContain(retired);
    reception.browser().get("/api/v1/orders/advising-doctors").andExpect(status().isForbidden());

    counter
        .browser()
        .post(
            "/api/v1/orders/requests",
            Map.of(
                "patientId",
                patientId,
                "doctorId",
                doctorId,
                "lines",
                List.of(Map.of("tariffId", ecg, "qty", 1))))
        .andExpect(status().isCreated());
    reception
        .browser()
        .get("/api/v1/orders/advised?patientId=" + patientId)
        .andExpect(jsonPath("$[0].doctor").value(name));
    counter
        .browser()
        .post(
            "/api/v1/orders/requests",
            Map.of(
                "patientId",
                patientId,
                "doctorId",
                Long.MAX_VALUE,
                "lines",
                List.of(Map.of("tariffId", ecg, "qty", 1))))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void rulesAndPermissionsAreCheckedOnTheServer() throws Exception {
    Person reception = person("RECEPTION");
    Person billing = person("BILLING");
    long patientId = patient(reception);
    long ecg = tariff("ECG perm " + System.nanoTime(), "INVESTIGATION", "300.00");
    long consult = tariff("Consult perm " + System.nanoTime(), "CONSULTATION", "300.00");

    reception
        .browser()
        .post(
            "/api/v1/bills",
            Map.of(
                "patientId",
                patientId,
                "requestedBy",
                "PATIENT",
                "lines",
                List.of(line(ecg, "1.5", null))))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("BAD_LINE"));
    reception
        .browser()
        .post(
            "/api/v1/orders/requests",
            Map.of("patientId", patientId, "lines", List.of(Map.of("tariffId", ecg, "qty", 1))))
        .andExpect(status().isForbidden());
    reception
        .browser()
        .post("/api/v1/orders/items/1/complete", Map.of())
        .andExpect(status().isForbidden());
    reception
        .browser()
        .get("/api/v1/orders/reconciliation?from=2026-12-01&to=2026-12-02")
        .andExpect(status().isForbidden());
    billing.browser().get("/api/v1/orders/service-worklist").andExpect(status().isForbidden());

    Person counter = person("SERVICE_COUNTER");
    counter
        .browser()
        .post(
            "/api/v1/orders/requests",
            Map.of("patientId", patientId, "lines", List.of(Map.of("tariffId", consult, "qty", 1))))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("BAD_LINE"));
    counter
        .browser()
        .post(
            "/api/v1/orders/requests",
            Map.of("patientId", patientId, "lines", List.of(Map.of("tariffId", ecg, "qty", 11))))
        .andExpect(status().isUnprocessableContent());
    Person owner = person("SUPER_ADMIN");
    owner
        .browser()
        .get("/api/v1/orders/reconciliation?from=2026-01-01&to=2026-12-31")
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("BAD_RANGE"));
  }
}
