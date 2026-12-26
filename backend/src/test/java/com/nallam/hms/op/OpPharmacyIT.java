package com.nallam.hms.op;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nallam.hms.MutableClock;
import com.nallam.hms.TestcontainersConfiguration;
import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.auth.Browser;
import com.nallam.hms.platform.auth.SignInStage;
import com.nallam.hms.platform.auth.TestAccounts;
import com.nallam.hms.platform.settings.SettingsCache;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Phase 6 "done when": reception registers a visit and takes the fee, the doctor calls the patient
 * and prescribes, the pharmacy sells that prescription (stock down and money in, together); then a
 * return and a cancellation wait for the owner, and the daily count is blind.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class OpPharmacyIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;
  @Autowired MutableClock clock;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;
  @Autowired StockLedger ledger;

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

  private static String unique() {
    return Long.toString(System.nanoTime(), 36).toUpperCase(Locale.ROOT);
  }

  private static <T> T read(ResultActions r, String path) throws Exception {
    return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
  }

  private static Map<String, Object> cash(String amount) {
    return Map.of("mode", "CASH", "amount", amount);
  }

  private long tariff(String name, String category, String rate) {
    String code = ("T" + unique()).substring(0, Math.min(12, ("T" + unique()).length()));
    jdbc.sql(
            "INSERT INTO tariff (code, name, category, charge_group, rate) VALUES (:c, :n, :cat, 'SERVICE', :r)")
        .param("c", code)
        .param("n", name)
        .param("cat", category)
        .param("r", new BigDecimal(rate))
        .update();
    return jdbc.sql("SELECT id FROM tariff WHERE code = :c")
        .param("c", code)
        .query(Long.class)
        .single();
  }

  /** A doctor in a new department, seeing OP every day, linked to {@code login}. */
  private long doctor(UserAccount login) {
    String dep = unique().substring(0, 4);
    jdbc.sql("INSERT INTO departments (code, name) VALUES (:c, :n)")
        .param("c", dep)
        .param("n", "Dept " + unique())
        .update();
    long depId =
        jdbc.sql("SELECT id FROM departments WHERE code = :c")
            .param("c", dep)
            .query(Long.class)
            .single();
    long feeNew = tariff("Consultation new " + unique(), "CONSULTATION", "500.00");
    long feeRevisit = tariff("Consultation revisit " + unique(), "CONSULTATION", "250.00");
    long ipVisit = tariff("IP visit " + unique(), "CONSULTATION", "400.00");
    String name = "Dr Test " + unique();
    jdbc.sql(
            "INSERT INTO doctors (user_id, department_id, name, room, fee_new_tariff_id,"
                + " fee_revisit_tariff_id, ip_visit_tariff_id) VALUES (:u, :d, :n, '12', :fn, :fr, :ip)")
        .param("u", login.getId())
        .param("d", depId)
        .param("n", name)
        .param("fn", feeNew)
        .param("fr", feeRevisit)
        .param("ip", ipVisit)
        .update();
    long id =
        jdbc.sql("SELECT id FROM doctors WHERE name = :n")
            .param("n", name)
            .query(Long.class)
            .single();
    for (int day = 0; day < 7; day++) {
      jdbc.sql(
              "INSERT INTO doctor_schedules (doctor_id, weekday, start_time, end_time)"
                  + " VALUES (:d, :w, '00:00', '23:59')")
          .param("d", id)
          .param("w", day)
          .update();
    }
    return id;
  }

  private long medicine(UserAccount by) {
    String name = "Paracetamol " + unique();
    jdbc.sql(
            "INSERT INTO items (item_type, brand_name, name_key, unit, gst_pct, reorder_level, created_at, created_by)"
                + " VALUES ('MEDICINE', :n, :k, 'TAB', 12, 0, NOW(3), :by)")
        .param("n", name)
        .param("k", name.toLowerCase(Locale.ROOT))
        .param("by", by.getId())
        .update();
    return jdbc.sql("SELECT id FROM items WHERE brand_name = :n")
        .param("n", name)
        .query(Long.class)
        .single();
  }

  private long pharmacyPlace() {
    return jdbc.sql("SELECT id FROM stock_locations WHERE code = 'PHARMACY'")
        .query(Long.class)
        .single();
  }

  private UserAccount stocker;

  private void actAs(UserAccount user) {
    List<SimpleGrantedAuthority> authorities =
        jdbc
            .sql(
                "SELECT p.code FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id"
                    + " WHERE rp.role_id = :role")
            .param("role", user.getRole().getId())
            .query(String.class)
            .list()
            .stream()
            .map(SimpleGrantedAuthority::new)
            .toList();
    AuthenticatedUser me =
        new AuthenticatedUser(
            user.getId(),
            user.getUsername(),
            user.getFullName(),
            user.getRole().getId(),
            user.getRole().getCode(),
            user.getRole().getName(),
            SignInStage.FULL,
            null,
            "127.0.0.1",
            Instant.now(),
            null,
            null);
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(me, null, authorities));
  }

  private long stock(long item, String batch, LocalDate expiry, int qty) {
    actAs(stocker);
    return tx.execute(
        s -> {
          long b =
              ledger.findOrCreateBatch(
                  item, batch, expiry, new BigDecimal("5.60"), new BigDecimal("3.00"));
          ledger.move(
              new StockLedger.Move(
                  item,
                  b,
                  pharmacyPlace(),
                  MovementType.GRN,
                  BigDecimal.valueOf(qty),
                  null,
                  "TEST",
                  null,
                  "test"));
          return b;
        });
  }

  private BigDecimal shelf(long item) {
    return tx.execute(s -> ledger.available(item, pharmacyPlace()));
  }

  @org.junit.jupiter.api.AfterEach
  void signOut() {
    SecurityContextHolder.clearContext();
  }

  private long patient(Person reception) throws Exception {
    Map<String, Object> f = new HashMap<>();
    f.put("fullName", "OP Patient");
    f.put("gender", "F");
    f.put("age", 34);
    f.put("mobile", "9" + String.format("%09d", Math.abs(System.nanoTime()) % 1_000_000_000L));
    f.put("city", "Hosur");
    ResultActions r =
        reception
            .browser()
            .post("/api/v1/patients", Map.of("patient", f, "differentPerson", true))
            .andExpect(status().isCreated());
    return ((Integer) read(r, "$.id")).longValue();
  }

  private int approvalFor(Person owner, String refType, long refId) throws Exception {
    ResultActions inbox = owner.browser().get("/api/v1/approvals").andExpect(status().isOk());
    List<Integer> ids =
        read(inbox, "$.items[?(@.refType == '" + refType + "' && @.refId == " + refId + ")].id");
    assertThat(ids).hasSize(1);
    return ids.getFirst();
  }

  @Test
  void aStickerSharedWithAnExpiredBatchFindsTheGoodOne() throws Exception {
    Person pharmacist = person("PHARMACY_STAFF");
    stocker = person("SUPER_ADMIN").user();
    long med = medicine(stocker);
    String no = "TWIN-" + unique();
    LocalDate today = LocalDate.now(clock);
    stock(med, no, today.minusDays(3), 50);
    long good = stock(med, no, today.plusYears(1), 5);
    pharmacist
        .browser()
        .get("/api/v1/pharmacy/scan?code=" + no)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.batchId").value((int) good))
        .andExpect(jsonPath("$.item.available").value(5));
  }

  @Test
  void aVisitIsPaidSeenAndPrescribedAndThePharmacySellsThePrescription() throws Exception {
    Person reception = person("RECEPTION");
    Person nurse = person("NURSE");
    Person doc = person("DOCTOR");
    Person pharmacist = person("PHARMACY_STAFF");
    Person owner = person("SUPER_ADMIN");
    long doctorId = doctor(doc.user());
    long patientId = patient(reception);
    long med = medicine(owner.user());
    stocker = owner.user();
    LocalDate today = LocalDate.now(clock);
    stock(med, "B-SOON-" + unique(), today.plusMonths(3), 5);
    stock(med, "B-LATE-" + unique(), today.plusMonths(12), 25);
    long ecg = tariff("ECG " + unique(), "INVESTIGATION", "300.00");
    long cbc = tariff("CBC " + unique(), "LAB", "350.00");
    jdbc.sql(
            """
            INSERT INTO lab_tests (tariff_id, department, sample_type, container, tat_hours, updated_at)
            VALUES (:id, 'Haematology', 'Blood (EDTA)', 'EDTA', 4, NOW(3))
            """)
        .param("id", cbc)
        .update();

    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    reception
        .browser()
        .get("/api/v1/op/doctors-today")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id == " + doctorId + ")].availableToday").value(true));
    reception
        .browser()
        .get("/api/v1/op/fee-preview?patientId=" + patientId + "&doctorId=" + doctorId)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.visitType").value("NEW"))
        .andExpect(jsonPath("$.fee").value(500.0));

    ResultActions made =
        reception
            .browser()
            .post(
                "/api/v1/op/visits",
                Map.of(
                    "patientId",
                    patientId,
                    "doctorId",
                    doctorId,
                    "emergency",
                    false,
                    "payment",
                    List.of(cash("500"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.token").value(org.hamcrest.Matchers.endsWith("-001")))
            .andExpect(jsonPath("$.feeStatus").value("PAID"))
            .andExpect(jsonPath("$.billNo").value(org.hamcrest.Matchers.startsWith("NH-OPD-")));
    int visitId = read(made, "$.id");
    reception
        .browser()
        .post(
            "/api/v1/op/visits",
            Map.of(
                "patientId",
                patientId,
                "doctorId",
                doctorId,
                "emergency",
                false,
                "payment",
                List.of()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ALREADY_WAITING"));

    nurse
        .browser()
        .put("/api/v1/op/visits/" + visitId + "/vitals", Map.of("bp", "80/120"))
        .andExpect(status().isUnprocessableContent());
    nurse
        .browser()
        .put(
            "/api/v1/op/visits/" + visitId + "/vitals",
            Map.of("bp", "118/76", "weight", "60", "height", "160"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("VITALS_DONE"))
        .andExpect(jsonPath("$.vitals.bmi").value("23.4"));

    doc.browser()
        .get("/api/v1/op/queue")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id == " + visitId + ")]").isNotEmpty());
    doc.browser()
        .post("/api/v1/op/queue/next", Map.of())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(visitId))
        .andExpect(jsonPath("$.status").value("IN_CONSULTATION"));

    Map<String, Object> sheet = new HashMap<>();
    sheet.put("complaints", "Fever for 3 days");
    sheet.put(
        "prescription",
        List.of(
            Map.of(
                "itemId",
                med,
                "dose",
                "1 tab",
                "frequency",
                "1-0-1",
                "days",
                5,
                "instructions",
                "After food")));
    sheet.put("tests", List.of(ecg, cbc));
    doc.browser()
        .post("/api/v1/op/visits/" + visitId + "/complete", sheet)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("DIAGNOSIS"));
    sheet.put("diagnosis", "Viral fever");
    sheet.put("followUpDate", today.minusDays(1).toString());
    doc.browser()
        .post("/api/v1/op/visits/" + visitId + "/complete", sheet)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("FOLLOW_UP"));
    sheet.put("followUpDate", today.plusDays(5).toString());
    doc.browser()
        .post("/api/v1/op/visits/" + visitId + "/complete", sheet)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.visit.status").value("COMPLETED"))
        .andExpect(jsonPath("$.caseSheet.locked").value(true))
        .andExpect(jsonPath("$.caseSheet.prescription[0].qty").value(10.0))
        .andExpect(jsonPath("$.caseSheet.testBillNo").exists());
    assertThat(
            jdbc.sql(
                    "SELECT COUNT(*) FROM lab_visits WHERE patient_id = :p AND doctor_id = :d"
                        + " AND came_by = 'DOCTOR'")
                .param("p", patientId)
                .param("d", doctorId)
                .query(Long.class)
                .single())
        .as("the doctor's lab test has its SID")
        .isEqualTo(1L);
    doc.browser()
        .put("/api/v1/op/visits/" + visitId + "/case-sheet", sheet)
        .andExpect(status().isConflict());

    reception
        .browser()
        .get("/api/v1/op/fee-preview?patientId=" + patientId + "&doctorId=" + doctorId)
        .andExpect(jsonPath("$.visitType").value("FOLLOW_UP"))
        .andExpect(jsonPath("$.fee").value(0.0));

    pharmacist
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    ResultActions rx =
        pharmacist
            .browser()
            .get("/api/v1/pharmacy/prescriptions?patientId=" + patientId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].items[0].qty").value(10.0))
            .andExpect(
                jsonPath("$[0].items[0].dosage").value("1 tab · 1-0-1 · 5 days · After food"));
    int orderItemId = read(rx, "$[0].items[0].orderItemId");

    ResultActions sale =
        pharmacist
            .browser()
            .post(
                "/api/v1/pharmacy/sales",
                Map.of(
                    "patientId", patientId,
                    "lines", List.of(Map.of("itemId", med, "qty", 10, "orderItemId", orderItemId)),
                    "payment", List.of(cash("56"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.billNo").value(org.hamcrest.Matchers.startsWith("NH-PH-")))
            .andExpect(jsonPath("$.channel").value("PRESCRIPTION"))
            .andExpect(jsonPath("$.status").value("PAID"))
            .andExpect(jsonPath("$.total").value(56.0))
            .andExpect(jsonPath("$.lines.length()").value(2))
            .andExpect(jsonPath("$.lines[0].qty").value(5.0))
            .andExpect(jsonPath("$.receiptNo").exists());
    int saleId = read(sale, "$.id");
    assertThat(shelf(med)).isEqualByComparingTo("20");
    pharmacist
        .browser()
        .get("/api/v1/pharmacy/prescriptions?patientId=" + patientId)
        .andExpect(jsonPath("$.length()").value(0));

    pharmacist
        .browser()
        .post(
            "/api/v1/pharmacy/sales",
            Map.of(
                "customerName", "Walk in",
                "lines", List.of(Map.of("itemId", med, "qty", 2)),
                "payment", List.of(cash("5"))))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("WALK_IN_PAYS"));
    pharmacist
        .browser()
        .post(
            "/api/v1/pharmacy/sales",
            Map.of(
                "customerName",
                "Walk in",
                "lines",
                List.of(Map.of("itemId", med, "qty", 50)),
                "payment",
                List.of()))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("NOT_ENOUGH"));

    pharmacist
        .browser()
        .get("/api/v1/pharmacy/shelf/items?ids=" + med)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].available").value(20.0));
    pharmacist
        .browser()
        .get("/api/v1/pharmacy/patients/" + patientId + "/sales")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.count").value(1))
        .andExpect(jsonPath("$.billed").value(56.0))
        .andExpect(jsonPath("$.balance").value(0.0))
        .andExpect(jsonPath("$.latest[0].id").value(saleId));
    reception
        .browser()
        .get("/api/v1/bills/by-patient/" + patientId)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.billed").value(1150.0))
        .andExpect(jsonPath("$.balance").value(650.0));
    reception
        .browser()
        .get("/api/v1/op/patients/" + patientId + "/visits")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(visitId));
    reception
        .browser()
        .get("/api/v1/op/visited-this-month")
        .andExpect(jsonPath("$.patients").value(org.hamcrest.Matchers.greaterThan(0)));
    nurse.browser().get("/api/v1/bills/by-patient/" + patientId).andExpect(status().isForbidden());
    doc.browser()
        .get("/api/v1/pharmacy/patients/" + patientId + "/sales")
        .andExpect(status().isForbidden());

    int lineId = read(sale, "$.lines[1].id");
    pharmacist
        .browser()
        .post(
            "/api/v1/pharmacy/sales/" + saleId + "/returns",
            Map.of(
                "reason",
                "Doctor changed the medicine",
                "lines",
                List.of(Map.of("saleLineId", lineId, "qty", 2, "disposition", "RESTOCK"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.returns[0].status").value("PENDING"));
    assertThat(shelf(med)).isEqualByComparingTo("20");
    int returnId =
        ((Integer)
            read(pharmacist.browser().get("/api/v1/pharmacy/sales/" + saleId), "$.returns[0].id"));
    owner
        .browser()
        .post(
            "/api/v1/approvals/" + approvalFor(owner, "PHARMACY_RETURN", returnId) + "/approve",
            Map.of("version", 0))
        .andExpect(status().isNoContent());
    assertThat(shelf(med)).isEqualByComparingTo("22");
    pharmacist
        .browser()
        .post("/api/v1/pharmacy/sales/" + saleId + "/refund", Map.of("payment", cash("0")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PAID"))
        .andExpect(jsonPath("$.refunded").value(11.2));

    ResultActions walkIn =
        pharmacist
            .browser()
            .post(
                "/api/v1/pharmacy/sales",
                Map.of(
                    "customerName",
                    "Walk in",
                    "customerPhone",
                    "9876543210",
                    "lines",
                    List.of(Map.of("itemId", med, "qty", 2)),
                    "payment",
                    List.of(cash("11"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.channel").value("COUNTER"))
            .andExpect(jsonPath("$.total").value(11.0))
            .andExpect(jsonPath("$.roundOff").value(-0.2));
    int walkInId = read(walkIn, "$.id");
    assertThat(shelf(med)).isEqualByComparingTo("20");
    pharmacist
        .browser()
        .post(
            "/api/v1/pharmacy/sales/" + walkInId + "/cancel",
            Map.of("version", (Integer) read(walkIn, "$.version"), "reason", "Billed twice"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCEL_PENDING"));
    owner
        .browser()
        .post(
            "/api/v1/approvals/" + approvalFor(owner, "PHARMACY_SALE", walkInId) + "/approve",
            Map.of("version", 0))
        .andExpect(status().isNoContent());
    assertThat(shelf(med)).isEqualByComparingTo("22");
    pharmacist
        .browser()
        .post("/api/v1/pharmacy/sales/" + walkInId + "/refund", Map.of("payment", cash("0")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(jsonPath("$.refunded").value(11.0));

    pharmacist
        .browser()
        .get("/api/v1/pharmacy/count")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("OPEN"))
        .andExpect(jsonPath("$.toCount[?(@.itemId == " + med + ")]").isNotEmpty())
        .andExpect(jsonPath("$.lines.length()").value(0));
    pharmacist
        .browser()
        .post(
            "/api/v1/pharmacy/count",
            Map.of("lines", List.of(Map.of("itemId", med, "counted", 21))))
        .andExpect(status().isUnprocessableContent());
    ResultActions counted =
        pharmacist
            .browser()
            .post(
                "/api/v1/pharmacy/count",
                Map.of(
                    "lines",
                    List.of(Map.of("itemId", med, "counted", 21, "remark", "One strip missing"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SUBMITTED"))
            .andExpect(jsonPath("$.lines[0].expected").value(22.0))
            .andExpect(jsonPath("$.lines[0].difference").value(-1.0));
    assertThat(shelf(med)).isEqualByComparingTo("22");
    owner
        .browser()
        .post(
            "/api/v1/pharmacy/counts/" + read(counted, "$.id") + "/review",
            Map.of("note", "Checked with the store"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REVIEWED"));

    owner
        .browser()
        .get("/api/v1/pharmacy/insights?from=" + today + "&to=" + today)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sales").value(44.8))
        .andExpect(jsonPath("$.cost").value(24.0));
    doc.browser().get("/api/v1/pharmacy/sales/" + saleId).andExpect(status().isForbidden());
  }
}
