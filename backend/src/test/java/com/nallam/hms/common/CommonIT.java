package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nallam.hms.MutableClock;
import com.nallam.hms.TestcontainersConfiguration;
import com.nallam.hms.common.approvals.api.ApprovalService;
import com.nallam.hms.common.approvals.api.ApprovalType;
import com.nallam.hms.common.approvals.application.ApprovalInbox;
import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import com.nallam.hms.common.orders.api.OrderEnums.OrderStatus;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import com.nallam.hms.common.orders.api.OrderEnums.Source;
import com.nallam.hms.common.orders.api.OrderService;
import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

/** Phase 4 "done when" (docs/modules/04-common.md §9): the common boxes against real MySQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class CommonIT {

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;
  @Autowired MutableClock clock;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;
  @Autowired ApprovalInbox approvals;
  @Autowired OrderService orders;
  @Autowired StockLedger stock;

  private record Person(UserAccount user, Browser browser) {}

  @BeforeEach
  void aFeeOfOneHundred() {
    jdbc.sql(
            "INSERT INTO settings (setting_key, module, value) VALUES ('op.registrationFee', 'op',"
                + " CAST('\"100\"' AS JSON)) ON DUPLICATE KEY UPDATE value = CAST('\"100\"' AS JSON)")
        .update();
    settingsCache.clear();
  }

  /** Other test classes expect the shipped state: no fee set. */
  @AfterEach
  void noFeeAgain() {
    jdbc.sql("DELETE FROM settings WHERE setting_key = 'op.registrationFee'").update();
    settingsCache.clear();
    SecurityContextHolder.clearContext();
  }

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

  /** For the Java-only boxes: act as this person, with their role's real permissions. */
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

  private <T> T inTx(Supplier<T> work) {
    return tx.execute(s -> work.get());
  }

  private static String uniqueMobile() {
    return "9" + String.format("%09d", Math.abs(System.nanoTime()) % 1_000_000_000L);
  }

  private static Map<String, Object> patient(String name, String mobile) {
    Map<String, Object> f = new HashMap<>();
    f.put("fullName", name);
    f.put("gender", "M");
    f.put("age", 41);
    f.put("mobile", mobile);
    f.put("city", "Hosur");
    return f;
  }

  private static Map<String, Object> cash(String amount, String tendered) {
    Map<String, Object> p = new HashMap<>();
    p.put("mode", "CASH");
    p.put("amount", amount);
    if (tendered != null) {
      p.put("tendered", tendered);
    }
    return p;
  }

  private static <T> T read(ResultActions r, String path) throws Exception {
    return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
  }

  private static int count(Map<Integer, Integer> notes) {
    return notes.entrySet().stream().mapToInt(e -> e.getKey() * e.getValue()).sum();
  }

  private ResultActions startShift(Browser b, Map<Integer, Integer> notes) throws Exception {
    return b.post("/api/v1/shifts", Map.of("slotName", "Morning", "count", notes));
  }

  private int patientsWithMobile(String mobile) {
    return jdbc.sql("SELECT COUNT(*) FROM patients WHERE mobile = :m")
        .param("m", mobile)
        .query(Integer.class)
        .single();
  }

  @Test
  void theFeeIsPaidWithTheRegistrationOrNothingIsSaved() throws Exception {
    Person reception = person("RECEPTION");
    String mobile = uniqueMobile();
    Map<String, Object> body =
        Map.of(
            "patient", patient("Murugan Selvam", mobile),
            "differentPerson", false,
            "payment", List.of(cash("100", "200")));

    reception
        .browser()
        .get("/api/v1/registration-fee")
        .andExpect(jsonPath("$.amount").value(100.0))
        .andExpect(jsonPath("$.canCollect").value(true));

    // No shift: the payment is refused and the patient is rolled back with it.
    reception
        .browser()
        .post("/api/v1/registrations", body)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("NO_OPEN_SHIFT"));
    assertThat(patientsWithMobile(mobile)).isZero();

    startShift(reception.browser(), Map.of(500, 2)).andExpect(status().isCreated());
    ResultActions made =
        reception
            .browser()
            .post("/api/v1/registrations", body)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.feeStatus").value("PAID"));
    String receiptNo = read(made, "$.receiptNo");
    assertThat(receiptNo).matches("RCT-\\d{4}-\\d{6}");
    reception
        .browser()
        .get("/api/v1/receipts/" + receiptNo)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.receipt.total").value(100.0))
        .andExpect(jsonPath("$.receipt.parts[0].changeGiven").value(100.0))
        .andExpect(jsonPath("$.patient.fullName").value("Murugan Selvam"))
        .andExpect(jsonPath("$.purpose").value("Registration fee (first registration)"));
    assertThat(
            jdbc.sql(
                    "SELECT COUNT(*) FROM audit_logs WHERE action = 'REGISTRATION_FEE_PAID'"
                        + " AND entity_id = :id")
                .param("id", Integer.toString(read(made, "$.patientId")))
                .query(Integer.class)
                .single())
        .isEqualTo(1);
  }

  @Test
  void aFeeLeftDueIsCollectedOnceAndForTheExactAmount() throws Exception {
    Person reception = person("RECEPTION");
    startShift(reception.browser(), Map.of(100, 5)).andExpect(status().isCreated());
    ResultActions made =
        reception
            .browser()
            .post(
                "/api/v1/registrations",
                Map.of(
                    "patient", patient("Kavitha Ravi", uniqueMobile()), "differentPerson", false))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.feeStatus").value("DUE"))
            .andExpect(jsonPath("$.receiptNo").doesNotExist());
    int id = read(made, "$.patientId");
    String path = "/api/v1/patients/" + id + "/registration-fee";

    reception
        .browser()
        .post(path, Map.of("payment", List.of(cash("90", null))))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("FEE_AMOUNT"));
    reception
        .browser()
        .post(path, Map.of("payment", List.of(Map.of("mode", "UPI", "amount", "100"))))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("REFERENCE_REQUIRED"));
    reception
        .browser()
        .post(
            path,
            Map.of(
                "payment",
                List.of(
                    cash("40", null),
                    Map.of("mode", "UPI", "amount", "60", "reference", "UPI-88213"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.feeStatus").value("PAID"));
    reception
        .browser()
        .post(path, Map.of("payment", List.of(cash("100", null))))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NO_FEE_DUE"));

    // A split payment is one receipt with two parts.
    assertThat(
            jdbc.sql(
                    "SELECT COUNT(DISTINCT receipt_no) * 10 + COUNT(*) FROM payments WHERE patient_id = :p")
                .param("p", id)
                .query(Integer.class)
                .single())
        .isEqualTo(12);
  }

  @Test
  void patientsRegisteredWithNoFeeSetOweNothing() throws Exception {
    jdbc.sql("DELETE FROM settings WHERE setting_key = 'op.registrationFee'").update();
    settingsCache.clear();
    Person reception = person("RECEPTION");
    reception
        .browser()
        .post(
            "/api/v1/registrations",
            Map.of("patient", patient("Arun Kumar", uniqueMobile()), "differentPerson", false))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.feeStatus").value("NOT_APPLICABLE"));
  }

  @Test
  void aPaymentSentTwiceIsTakenOnce() throws Exception {
    Person p = person("RECEPTION");
    startShift(p.browser(), Map.of(100, 10)).andExpect(status().isCreated());
    String name = "Pressed Twice " + System.nanoTime();
    String key = "press-" + System.nanoTime();
    Map<String, Object> body =
        Map.of(
            "patient", patient(name, uniqueMobile()),
            "differentPerson", true,
            "payment", List.of(cash("100", null)));
    ExecutorService pool = Executors.newFixedThreadPool(3);
    List<String> receipts = new ArrayList<>();
    try {
      Callable<String> press =
          () ->
              read(
                  p.browser()
                      .postOnce("/api/v1/registrations", key, body)
                      .andExpect(status().isCreated()),
                  "$.receiptNo");
      for (Future<String> f : pool.invokeAll(List.of(press, press, press))) {
        receipts.add(f.get());
      }
    } finally {
      pool.shutdownNow();
    }
    assertThat(receipts).hasSize(3).containsOnly(receipts.getFirst());
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM patients WHERE full_name = :n")
                .param("n", name)
                .query(Integer.class)
                .single())
        .isEqualTo(1);

    ResultActions again =
        p.browser()
            .postOnce("/api/v1/registrations", key + "-new", body)
            .andExpect(status().isCreated());
    assertThat(CommonIT.<String>read(again, "$.receiptNo")).isNotEqualTo(receipts.getFirst());
    p.browser().postOnce("/api/v1/registrations", "no", body).andExpect(status().isBadRequest());
  }

  @Test
  void aRefusedPostingKeepsNothingSoTheSameKeyMayTryAgain() throws Exception {
    Person p = person("RECEPTION");
    String key = "retry-" + System.nanoTime();
    Map<String, Object> body =
        Map.of(
            "patient", patient("No Shift Yet", uniqueMobile()),
            "differentPerson", true,
            "payment", List.of(cash("100", null)));
    p.browser().postOnce("/api/v1/registrations", key, body).andExpect(status().is4xxClientError());
    startShift(p.browser(), Map.of(100, 10)).andExpect(status().isCreated());
    p.browser().postOnce("/api/v1/registrations", key, body).andExpect(status().isCreated());
    person("DOCTOR")
        .browser()
        .postOnce("/api/v1/registrations", key, body)
        .andExpect(status().isForbidden());
  }

  @Test
  void aDrawerCannotBeTakenOverWhileYourOwnShiftRuns() throws Exception {
    Person first = person("RECEPTION");
    Person next = person("RECEPTION");
    Map<Integer, Integer> cash = Map.of(500, 2);
    startShift(next.browser(), cash).andExpect(status().isCreated());
    int shiftId = read(startShift(first.browser(), cash), "$.shift.id");
    first
        .browser()
        .post(
            "/api/v1/shifts/" + shiftId + "/close",
            Map.of("version", 0, "count", cash, "handoverTo", next.user().getId()))
        .andExpect(status().isOk());
    next.browser()
        .post("/api/v1/shifts/" + shiftId + "/handover/accept", Map.of())
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CLOSE_FIRST"));
  }

  @Test
  void parallelReceiptsAreNumberedWithoutGapsOrRepeats() throws Exception {
    int counters = 8;
    List<Person> people = new ArrayList<>();
    for (int i = 0; i < counters; i++) {
      Person p = person("RECEPTION");
      startShift(p.browser(), Map.of(100, 10)).andExpect(status().isCreated());
      people.add(p);
    }
    ExecutorService pool = Executors.newFixedThreadPool(counters);
    try {
      List<Future<String>> results = new ArrayList<>();
      for (Person p : people) {
        Callable<String> pay =
            () ->
                read(
                    p.browser()
                        .post(
                            "/api/v1/registrations",
                            Map.of(
                                "patient", patient("Parallel Patient", uniqueMobile()),
                                "differentPerson", true,
                                "payment", List.of(cash("100", null))))
                        .andExpect(status().isCreated()),
                    "$.receiptNo");
        results.add(pool.submit(pay));
      }
      List<Integer> numbers = new ArrayList<>();
      for (Future<String> f : results) {
        numbers.add(Integer.parseInt(f.get().substring(f.get().length() - 6)));
      }
      numbers.sort(Integer::compare);
      assertThat(numbers).doesNotHaveDuplicates();
      assertThat(numbers.getLast() - numbers.getFirst()).isEqualTo(counters - 1);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void aShiftRunsFromStartToHandoverToVerification() throws Exception {
    Person first = person("RECEPTION");
    Person next = person("RECEPTION");
    Person owner = person("SUPER_ADMIN");
    Map<Integer, Integer> opening = Map.of(500, 2);

    first.browser().get("/api/v1/shifts/current").andExpect(jsonPath("$.shift").doesNotExist());
    ResultActions started =
        startShift(first.browser(), opening)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.shift.openingFloat").value(1000.0))
            .andExpect(jsonPath("$.shift.status").value("OPEN"));
    int shiftId = read(started, "$.shift.id");
    startShift(first.browser(), opening)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ALREADY_RUNNING"));

    first
        .browser()
        .post(
            "/api/v1/registrations",
            Map.of(
                "patient", patient("Shift Patient", uniqueMobile()),
                "differentPerson", true,
                "payment", List.of(cash("100", "100"))))
        .andExpect(status().isCreated());
    ResultActions now =
        first
            .browser()
            .get("/api/v1/shifts/" + shiftId)
            .andExpect(jsonPath("$.summary.expectedCash").value(1100.0))
            .andExpect(jsonPath("$.transactions.length()").value(1));
    int version = read(now, "$.shift.version");

    Map<Integer, Integer> closing = Map.of(500, 2);
    assertThat(count(closing)).isEqualTo(1000);
    first
        .browser()
        .post(
            "/api/v1/shifts/" + shiftId + "/close",
            Map.of("version", version, "count", closing, "handoverTo", next.user().getId()))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("NOTE_REQUIRED"));
    first
        .browser()
        .post(
            "/api/v1/shifts/" + shiftId + "/close",
            Map.of(
                "version",
                version,
                "count",
                closing,
                "handoverTo",
                next.user().getId(),
                "note",
                "Paid the courier from the drawer"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shift.status").value("HANDOVER_PENDING"))
        .andExpect(jsonPath("$.shift.difference").value(-100.0));

    // The receiver must answer the handover before starting their own shift.
    startShift(next.browser(), opening)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("HANDOVER_WAITING"));
    next.browser()
        .get("/api/v1/shifts/current")
        .andExpect(jsonPath("$.pendingHandover.shift.id").value(shiftId));
    next.browser()
        .post("/api/v1/shifts/" + shiftId + "/handover/accept", Map.of())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shift.status").value("HANDED_OVER"));

    first.browser().post("/api/v1/shifts/" + shiftId + "/verify").andExpect(status().isForbidden());
    owner
        .browser()
        .post("/api/v1/shifts/" + shiftId + "/verify")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shift.status").value("VERIFIED"));
    String today = LocalDate.now(clock).toString();
    ResultActions register =
        owner
            .browser()
            .get("/api/v1/shifts?from=" + today + "&to=" + today)
            .andExpect(status().isOk());
    List<Integer> ids = read(register, "$.rows[*].id");
    assertThat(ids).contains(shiftId);
    owner.browser().get("/api/v1/audit-logs/chain").andExpect(jsonPath("$.verified").value(true));
  }

  @Test
  void cashAndReportEndpointsRefuseRolesWithoutTheResponsibility() throws Exception {
    Person lab = person("LAB");
    lab.browser().get("/api/v1/shifts/current").andExpect(status().isForbidden());
    lab.browser().get("/api/v1/approvals").andExpect(status().isForbidden());
    lab.browser()
        .post("/api/v1/patients/1/registration-fee", Map.of("payment", List.of(cash("100", null))))
        .andExpect(status().isForbidden());
    Person reception = person("RECEPTION");
    reception
        .browser()
        .get("/api/v1/shifts?from=2026-12-01&to=2026-12-02")
        .andExpect(status().isForbidden());
    reception.browser().get("/api/v1/approvals/count").andExpect(status().isForbidden());
  }

  @Test
  void aRequestIsDecidedBySomeoneElseWithTheRightResponsibility() throws Exception {
    Person billing = person("BILLING");
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");

    actAs(billing.user());
    ApprovalService.Requested asked =
        inTx(
            () ->
                approvals.request(
                    new ApprovalService.NewRequest(
                        ApprovalType.DISCOUNT,
                        "TEST_BILL",
                        42L,
                        "OP-00042",
                        null,
                        new BigDecimal("350.00"),
                        new BigDecimal("15"),
                        "Staff family member",
                        Map.of("billTotal", "2333.00"))));
    assertThat(asked.approvedAtOnce()).isFalse();
    SecurityContextHolder.clearContext();

    ResultActions inbox = admin.browser().get("/api/v1/approvals").andExpect(status().isOk());
    List<Integer> ids = read(inbox, "$.items[*].id");
    assertThat(ids).contains((int) asked.requestId());
    admin.browser().get("/api/v1/approvals/count").andExpect(status().isOk());
    String base = "/api/v1/approvals/" + asked.requestId();
    admin
        .browser()
        .post(base + "/reject", Map.of("version", 0))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("REJECT_REASON"));
    reception.browser().post(base + "/withdraw").andExpect(status().isForbidden());
    admin
        .browser()
        .post(base + "/approve", Map.of("version", 0, "note", "OK"))
        .andExpect(status().isNoContent());
    admin.browser().post(base + "/approve", Map.of("version", 1)).andExpect(status().isConflict());
    assertThat(
            jdbc.sql(
                    "SELECT COUNT(*) FROM notifications WHERE target_user_id = :u AND type = 'APPROVAL_DECIDED'")
                .param("u", billing.user().getId())
                .query(Integer.class)
                .single())
        .isEqualTo(1);

    // An approver's own request is done at once, recorded as theirs.
    actAs(admin.user());
    ApprovalService.Requested own =
        inTx(
            () ->
                approvals.request(
                    new ApprovalService.NewRequest(
                        ApprovalType.STOCK_CORRECTION,
                        "TEST_ADJ",
                        7L,
                        "ADJ-7",
                        null,
                        null,
                        null,
                        "Broken strip",
                        Map.of())));
    assertThat(own.approvedAtOnce()).isTrue();

    // A requester who cannot decide cannot approve someone else's either.
    actAs(billing.user());
    assertThatThrownBy(
            () ->
                inTx(
                    () -> {
                      approvals.approve(asked.requestId(), 1, null);
                      return null;
                    }))
        .isInstanceOf(PermissionDeniedException.class);
  }

  private long anItem(UserAccount by) {
    String name = "Paracetamol 500 " + System.nanoTime();
    jdbc.sql(
            "INSERT INTO items (item_type, brand_name, name_key, unit, created_at, created_by)"
                + " VALUES ('MEDICINE', :n, :k, 'TAB', NOW(3), :by)")
        .param("n", name)
        .param("k", name.toLowerCase(java.util.Locale.ROOT))
        .param("by", by.getId())
        .update();
    return jdbc.sql("SELECT id FROM items WHERE brand_name = :n")
        .param("n", name)
        .query(Long.class)
        .single();
  }

  private long location(String code) {
    return jdbc.sql("SELECT id FROM stock_locations WHERE code = :c")
        .param("c", code)
        .query(Long.class)
        .single();
  }

  @Test
  void stockMovesOnlyThroughTheLedgerAndNeverBelowZero() throws Exception {
    Person store = person("STORE_INCHARGE");
    actAs(store.user());
    long item = anItem(store.user());
    long central = location("CENTRAL_STORE");
    long batch =
        inTx(
            () ->
                stock.findOrCreateBatch(
                    item,
                    " b-101 ",
                    LocalDate.now(clock).plusYears(1),
                    new BigDecimal("2.50"),
                    null));
    LocalDate expiry = LocalDate.now(clock).plusYears(1);
    assertThat(inTx(() -> stock.findOrCreateBatch(item, "B-101", expiry, null, null)))
        .isEqualTo(batch);
    long other = inTx(() -> stock.findOrCreateBatch(item, "B-101", expiry.plusDays(1), null, null));
    assertThat(other).isNotEqualTo(batch);
    long none = inTx(() -> stock.findOrCreateBatch(item, "B-101", null, null, null));
    assertThat(none).isNotIn(batch, other);
    assertThat(inTx(() -> stock.findOrCreateBatch(item, "b-101", null, null, null)))
        .isEqualTo(none);
    inTx(
        () ->
            stock.move(
                new StockLedger.Move(
                    item,
                    batch,
                    central,
                    MovementType.GRN,
                    new BigDecimal("100"),
                    null,
                    "TEST",
                    1L,
                    null)));

    int threads = 12;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    var auth = SecurityContextHolder.getContext().getAuthentication();
    try {
      List<Future<Boolean>> takes = new ArrayList<>();
      for (int i = 0; i < threads; i++) {
        takes.add(
            pool.submit(
                () -> {
                  SecurityContextHolder.getContext().setAuthentication(auth);
                  try {
                    inTx(
                        () ->
                            stock.move(
                                new StockLedger.Move(
                                    item,
                                    batch,
                                    central,
                                    MovementType.ADJUSTMENT,
                                    null,
                                    new BigDecimal("10"),
                                    "TEST",
                                    2L,
                                    "count")));
                    return true;
                  } catch (BusinessRuleException e) {
                    return false;
                  } finally {
                    SecurityContextHolder.clearContext();
                  }
                }));
      }
      int ok = 0;
      for (Future<Boolean> f : takes) {
        ok += f.get() ? 1 : 0;
      }
      assertThat(ok).isEqualTo(10);
    } finally {
      pool.shutdownNow();
    }
    assertThat(stock.available(item, central)).isEqualByComparingTo("0");
    assertThat(
            jdbc.sql("SELECT SUM(qty_in) - SUM(qty_out) FROM stock_movements WHERE batch_id = :b")
                .param("b", batch)
                .query(BigDecimal.class)
                .single())
        .isEqualByComparingTo("0");
    assertThat(stock.suggestFefo(item, central, null)).isEmpty();
  }

  @Test
  void anOrderIsNumberedAndFollowsItsLines() throws Exception {
    Person reception = person("RECEPTION");
    ResultActions made =
        reception
            .browser()
            .post(
                "/api/v1/registrations",
                Map.of(
                    "patient", patient("Order Patient", uniqueMobile()), "differentPerson", true))
            .andExpect(status().isCreated());
    long patientId = ((Integer) read(made, "$.patientId")).longValue();
    actAs(reception.user());
    long item = anItem(reception.user());
    OrderService.OrderView order =
        inTx(
            () ->
                orders.create(
                    new OrderService.NewOrder(
                        patientId,
                        Source.OP,
                        null,
                        null,
                        null,
                        null,
                        Priority.ROUTINE,
                        null,
                        List.of(
                            new OrderService.NewItem(
                                ItemKind.DRUG, null, item, new BigDecimal("10"), "1-0-1")))));
    assertThat(order.orderNo()).matches("ORD-\\d{5}");
    assertThat(orders.findOpen(ItemKind.DRUG, patientId))
        .extracting(OrderService.OrderView::id)
        .contains(order.id());
    long line = order.items().getFirst().id();
    assertThatThrownBy(() -> inTx(() -> orders.markItemStatus(line, ItemStatus.COMPLETED)))
        .isInstanceOf(com.nallam.hms.platform.api.error.ConflictException.class);
    inTx(() -> orders.markItemStatus(line, ItemStatus.BILLED));
    inTx(() -> orders.markItemStatus(line, ItemStatus.PAID));
    OrderService.OrderView done = inTx(() -> orders.markItemStatus(line, ItemStatus.COMPLETED));
    assertThat(done.status()).isEqualTo(OrderStatus.COMPLETED);
    assertThat(orders.findOpen(ItemKind.DRUG, patientId)).isEmpty();
  }
}
