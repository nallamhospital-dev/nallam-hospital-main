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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

/** Phase 5 billing "done when" (docs/modules/05-billing.md): a bill, paid, cancelled, refunded. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class BillingIT {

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

  private long service(String name, String category, String rate) {
    String code = "T" + Long.toString(System.nanoTime(), 36).toUpperCase(java.util.Locale.ROOT);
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
    f.put("fullName", "Billing Patient");
    f.put("gender", "M");
    f.put("age", 45);
    f.put("mobile", "9" + String.format("%09d", Math.abs(System.nanoTime()) % 1_000_000_000L));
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

  private static Map<String, Object> cash(String amount) {
    return Map.of("mode", "CASH", "amount", amount);
  }

  private Map<String, Object> bill(
      long patient,
      List<Map<String, Object>> lines,
      String discount,
      String reason,
      List<?> payment) {
    Map<String, Object> b = new HashMap<>();
    b.put("patientId", patient);
    b.put("requestedBy", "PATIENT");
    b.put("lines", lines);
    if (discount != null) {
      b.put("discount", discount);
      b.put("discountReason", reason);
    }
    if (payment != null) {
      b.put("payment", payment);
    }
    return b;
  }

  @Test
  void aBillIsPaidInTheShiftThenCancelledAndRefundedOnlyAfterTheOwnersYes() throws Exception {
    Person reception = person("RECEPTION");
    Person owner = person("SUPER_ADMIN");
    long patientId = patient(reception);
    long ecg = service("ECG test " + System.nanoTime(), "INVESTIGATION", "300.00");
    long inj = service("Injection test " + System.nanoTime(), "PROCEDURE", "100.00");
    long bed = service("Bed test " + System.nanoTime(), "BED", "1500.00");
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());

    reception
        .browser()
        .get("/api/v1/bills/tariff?q=test")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id == " + bed + ")]").isEmpty());
    reception
        .browser()
        .post(
            "/api/v1/bills",
            bill(patientId, List.of(Map.of("tariffId", bed, "qty", 1)), null, null, null))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("BAD_LINE"));

    ResultActions made =
        reception
            .browser()
            .post(
                "/api/v1/bills",
                bill(
                    patientId,
                    List.of(Map.of("tariffId", ecg, "qty", 1), Map.of("tariffId", inj, "qty", 2)),
                    null,
                    null,
                    List.of(cash("500"))))
            .andExpect(status().isCreated())
            .andExpect(
                jsonPath("$.billNo")
                    .value(org.hamcrest.Matchers.matchesPattern("NH-OPD-[A-Z]\\d{6}")))
            .andExpect(jsonPath("$.gross").value(500.0))
            .andExpect(jsonPath("$.payable").value(500.0))
            .andExpect(jsonPath("$.status").value("PAID"))
            .andExpect(jsonPath("$.lines.length()").value(2))
            .andExpect(jsonPath("$.payments[0].receiptNo").exists());
    int billId = read(made, "$.id");
    int version = read(made, "$.version");

    reception
        .browser()
        .post("/api/v1/bills/" + billId + "/payments", Map.of("payment", List.of(cash("1"))))
        .andExpect(status().isConflict());
    reception
        .browser()
        .post(
            "/api/v1/bills/" + billId + "/cancel",
            Map.of("version", version, "reason", "ECG machine down"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCEL_PENDING"));
    reception
        .browser()
        .post("/api/v1/bills/" + billId + "/refund", Map.of("payment", List.of(cash("500"))))
        .andExpect(status().isConflict());

    ResultActions inbox = owner.browser().get("/api/v1/approvals").andExpect(status().isOk());
    List<Integer> ids = read(inbox, "$.items[?(@.refId == " + billId + ")].id");
    assertThat(ids).hasSize(1);
    owner
        .browser()
        .post("/api/v1/approvals/" + ids.getFirst() + "/approve", Map.of("version", 0))
        .andExpect(status().isNoContent());
    reception
        .browser()
        .get("/api/v1/bills/" + billId)
        .andExpect(jsonPath("$.status").value("REFUND_DUE"));

    reception
        .browser()
        .post("/api/v1/bills/" + billId + "/refund", Map.of("payment", List.of(cash("450"))))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("REFUND_AMOUNT"));
    reception
        .browser()
        .post("/api/v1/bills/" + billId + "/refund", Map.of("payment", List.of(cash("500"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(jsonPath("$.refunded").value(500.0))
        .andExpect(jsonPath("$.payments.length()").value(2));

    String today = LocalDate.now(clock).toString();
    owner
        .browser()
        .get("/api/v1/bills?from=" + today + "&to=" + today + "&q=Billing Patient")
        .andExpect(status().isOk());
    owner.browser().get("/api/v1/audit-logs/chain").andExpect(jsonPath("$.verified").value(true));
  }

  @Test
  void billingStaffCollectInTheirOwnShift() throws Exception {
    Person billing = person("BILLING");
    long patientId = patient(person("RECEPTION"));
    long ecg = service("ECG own shift " + System.nanoTime(), "INVESTIGATION", "300.00");
    Map<String, Object> paid =
        bill(
            patientId,
            List.of(Map.of("tariffId", ecg, "qty", 1)),
            null,
            null,
            List.of(cash("300")));
    billing.browser().post("/api/v1/bills", paid).andExpect(status().is4xxClientError());
    assertThat(countFor("bills", patientId)).isZero();

    billing
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.shift.counter").value("MAIN"));
    billing
        .browser()
        .post("/api/v1/bills", paid)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("PAID"));
    billing
        .browser()
        .get("/api/v1/shifts/current")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shift.summary.expectedCash").value(1300.0));
    billing
        .browser()
        .get("/api/v1/shifts?from=2026-12-01&to=2026-12-02")
        .andExpect(status().isForbidden());
  }

  @Test
  void aHospitalBillRefusesAnyDiscountSavesNothingAndAsksNobody() throws Exception {
    Person reception = person("RECEPTION");
    long patientId = patient(reception);
    long xray = service("Xray test " + System.nanoTime(), "INVESTIGATION", "1000.00");
    List<Map<String, Object>> lines = List.of(Map.of("tariffId", xray, "qty", 1));
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());

    for (String discount : List.of("50", "300", "0.01", "-10")) {
      reception
          .browser()
          .post("/api/v1/bills", bill(patientId, lines, discount, "Staff family", null))
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("NO_DISCOUNT"))
          .andExpect(jsonPath("$.message").value("Discounts are given on IP bills only."));
    }
    reception
        .browser()
        .post("/api/v1/bills", bill(patientId, lines, "100", "Staff family", List.of(cash("900"))))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("NO_DISCOUNT"));
    assertThat(countFor("bills", patientId)).isZero();
    assertThat(countFor("approval_requests", patientId)).isZero();
    assertThat(countFor("payments", patientId)).isZero();

    reception
        .browser()
        .post("/api/v1/bills", bill(patientId, lines, "0", null, List.of(cash("1000"))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.gross").value(1000.0))
        .andExpect(jsonPath("$.discount").value(0.0))
        .andExpect(jsonPath("$.payable").value(1000.0))
        .andExpect(jsonPath("$.status").value("PAID"));
    assertThat(countFor("approval_requests", patientId)).isZero();
  }

  /** Bills saved before D-050 may still wait on a discount; the owner's answer must still land. */
  @Test
  void aDiscountSavedBeforeTheRuleChangeStillTakesTheOwnersAnswer() throws Exception {
    Person reception = person("RECEPTION");
    Person owner = person("SUPER_ADMIN");
    long patientId = patient(reception);
    long xray = service("Xray test " + System.nanoTime(), "INVESTIGATION", "1000.00");
    ResultActions made =
        reception
            .browser()
            .post(
                "/api/v1/bills",
                bill(patientId, List.of(Map.of("tariffId", xray, "qty", 1)), null, null, null))
            .andExpect(status().isCreated());
    int billId = read(made, "$.id");
    jdbc.sql(
            "INSERT INTO approval_requests (type, ref_type, ref_id, ref_label, patient_id, amount,"
                + " pct, reason, status, requested_by, requested_at) VALUES ('HOSPITAL_DISCOUNT',"
                + " 'BILL', :bill, 'old bill', :patient, 300, 30, 'Staff family', 'PENDING', :by,"
                + " NOW(3))")
        .param("bill", billId)
        .param("patient", patientId)
        .param("by", reception.user().getId())
        .update();
    long requestId =
        jdbc.sql("SELECT id FROM approval_requests WHERE ref_type = 'BILL' AND ref_id = :bill")
            .param("bill", billId)
            .query(Long.class)
            .single();
    jdbc.sql(
            "UPDATE bills SET discount = 300, discount_reason = 'Staff family', net = 700,"
                + " payable = 700, status = 'DISCOUNT_PENDING', approval_id = :req WHERE id = :bill")
        .param("req", requestId)
        .param("bill", billId)
        .update();
    reception
        .browser()
        .get("/api/v1/bills/" + billId)
        .andExpect(jsonPath("$.discount").value(300.0))
        .andExpect(jsonPath("$.status").value("DISCOUNT_PENDING"));

    owner
        .browser()
        .post(
            "/api/v1/approvals/" + requestId + "/reject",
            Map.of("version", 0, "note", "Not eligible"))
        .andExpect(status().isNoContent());
    reception
        .browser()
        .get("/api/v1/bills/" + billId)
        .andExpect(jsonPath("$.status").value("UNPAID"))
        .andExpect(jsonPath("$.discount").value(0.0))
        .andExpect(jsonPath("$.payable").value(1000.0));
  }

  /** NH-OPD-B000001 is count 1,000,000: the series letter carries on from A999999 (D-051). */
  private static long countOf(String billNo) {
    assertThat(billNo).matches("NH-OPD-[A-Z]\\d{6}");
    char series = billNo.charAt(billNo.length() - 7);
    return (series - 'A') * 999_999L + Long.parseLong(billNo.substring(billNo.length() - 6));
  }

  @Test
  void billNumbersMoveToTheNextSeriesAndOldNumbersStillOpen() throws Exception {
    Person reception = person("RECEPTION");
    long patientId = patient(reception);
    long svc = service("Series test " + System.nanoTime(), "PROCEDURE", "100.00");
    List<Map<String, Object>> lines = List.of(Map.of("tariffId", svc, "qty", 1));
    jdbc.sql(
            "INSERT INTO number_sequences (seq_key, period, current_value)"
                + " VALUES ('OPD_BILL', '-', 999998)"
                + " ON DUPLICATE KEY UPDATE current_value = GREATEST(current_value, 999998)")
        .update();

    ResultActions last =
        reception
            .browser()
            .post("/api/v1/bills", bill(patientId, lines, null, null, null))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.billNo").value("NH-OPD-A999999"));
    reception
        .browser()
        .post("/api/v1/bills", bill(patientId, lines, null, null, null))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.billNo").value("NH-OPD-B000001"));

    int oldId = read(last, "$.id");
    String oldNo = "HB-2026-" + String.format("%05d", Math.abs(System.nanoTime()) % 100_000L);
    jdbc.sql("UPDATE bills SET bill_no = :no WHERE id = :id")
        .param("no", oldNo)
        .param("id", oldId)
        .update();
    reception
        .browser()
        .get("/api/v1/bills/" + oldId)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.billNo").value(oldNo));
    String today = LocalDate.now(clock).toString();
    reception
        .browser()
        .get("/api/v1/bills?from=" + today + "&to=" + today + "&q=" + oldNo)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].billNo").value(oldNo));
  }

  private long countFor(String table, long patientId) {
    return jdbc.sql("SELECT COUNT(*) FROM " + table + " WHERE patient_id = :p")
        .param("p", patientId)
        .query(Long.class)
        .single();
  }

  @Test
  void manyCountersBillAtOnceWithUniqueGapFreeNumbers() throws Exception {
    int counters = 8;
    long svc = service("Dressing test " + System.nanoTime(), "PROCEDURE", "200.00");
    List<Person> people = new ArrayList<>();
    List<Long> patients = new ArrayList<>();
    for (int i = 0; i < counters; i++) {
      Person p = person("RECEPTION");
      p.browser()
          .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(100, 5)))
          .andExpect(status().isCreated());
      people.add(p);
      patients.add(patient(p));
    }
    ExecutorService pool = Executors.newFixedThreadPool(counters);
    try {
      List<Future<String>> nos = new ArrayList<>();
      for (int i = 0; i < counters; i++) {
        Person p = people.get(i);
        long pid = patients.get(i);
        nos.add(
            pool.submit(
                () ->
                    read(
                        p.browser()
                            .post(
                                "/api/v1/bills",
                                bill(
                                    pid,
                                    List.of(Map.of("tariffId", svc, "qty", 1)),
                                    null,
                                    null,
                                    List.of(cash("200"))))
                            .andExpect(status().isCreated()),
                        "$.billNo")));
      }
      List<Long> seq = new ArrayList<>();
      for (Future<String> f : nos) {
        seq.add(countOf(f.get()));
      }
      seq.sort(Long::compare);
      assertThat(seq).doesNotHaveDuplicates();
      assertThat(seq.getLast() - seq.getFirst()).isEqualTo(counters - 1);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void rolesWithoutBillingResponsibilitiesAreRefused() throws Exception {
    Person lab = person("LAB");
    lab.browser().get("/api/v1/bills/tariff?q=x").andExpect(status().isForbidden());
    lab.browser().get("/api/v1/bills/1").andExpect(status().isForbidden());
    lab.browser()
        .post(
            "/api/v1/bills",
            Map.of("patientId", 1, "lines", List.of(Map.of("tariffId", 1, "qty", 1))))
        .andExpect(status().isForbidden());
    lab.browser().get("/api/v1/print-profile").andExpect(status().isOk());
  }

  @Test
  void anUnpaidBillGoesOnCreditWithTheOwnersYesAndTheDayClosingAddsUp() throws Exception {
    Person reception = person("RECEPTION");
    Person owner = person("SUPER_ADMIN");
    long patientId = patient(reception);
    long svc = service("Credit test " + System.nanoTime(), "PROCEDURE", "500.00");
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    ResultActions made =
        reception
            .browser()
            .post(
                "/api/v1/bills",
                bill(
                    patientId,
                    List.of(Map.of("tariffId", svc, "qty", 1)),
                    null,
                    null,
                    List.of(cash("200"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PARTIALLY_PAID"));
    int billId = read(made, "$.id");

    List<Integer> desk = read(reception.browser().get("/api/v1/bills/desk"), "$[*].id");
    assertThat(desk).contains(billId);
    reception
        .browser()
        .post("/api/v1/bills/" + billId + "/credit", Map.of("type", "CREDIT"))
        .andExpect(status().isUnprocessableContent());
    reception
        .browser()
        .post(
            "/api/v1/bills/" + billId + "/credit",
            Map.of("type", "CREDIT", "reason", "Pays on Friday"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.creditStatus").value("PENDING"));
    reception
        .browser()
        .post("/api/v1/bills/" + billId + "/credit", Map.of("type", "EMERGENCY", "reason", "again"))
        .andExpect(status().isConflict());
    ResultActions inbox = owner.browser().get("/api/v1/approvals");
    List<Integer> ids =
        read(inbox, "$.items[?(@.refId == " + billId + " && @.type == 'CREDIT')].id");
    owner
        .browser()
        .post("/api/v1/approvals/" + ids.getFirst() + "/approve", Map.of("version", 0))
        .andExpect(status().isNoContent());
    reception
        .browser()
        .get("/api/v1/bills/" + billId)
        .andExpect(jsonPath("$.creditStatus").value("APPROVED"));

    String today = LocalDate.now(clock).toString();
    reception
        .browser()
        .get("/api/v1/reports/collections?from=" + today + "&to=" + today)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.everyone").value(false))
        .andExpect(jsonPath("$.total.net").value(200.0))
        .andExpect(jsonPath("$.bills.bills").value(1));
    owner
        .browser()
        .get("/api/v1/reports/collections?from=" + today + "&to=" + today)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.everyone").value(true));
    owner
        .browser()
        .get("/api/v1/reports/collections?from=2026-01-01&to=2026-12-31")
        .andExpect(status().isUnprocessableContent());
  }
}
