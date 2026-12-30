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
import java.math.BigDecimal;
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
 * Lab Part 3, slice L3a (docs/modules/07-lab-part2.md §12: S1-S12, T23, T24): supplier to store to
 * lab, kits used when a tube is drawn, repeats, QC, blind counts and used versus billed.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class LabStockIT {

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

  private static <T> T read(ResultActions r, String path) throws Exception {
    return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
  }

  private static String unique() {
    return Long.toString(System.nanoTime(), 36).toUpperCase(java.util.Locale.ROOT);
  }

  private static Map<String, Object> itemForm(String name, String kind, int ask, int keep) {
    Map<String, Object> f = new HashMap<>();
    f.put("name", name);
    f.put("kind", kind);
    f.put("unit", "TUBE".equals(kind) ? "tube" : "test");
    f.put("packLabel", "kit");
    f.put("packSize", 50);
    f.put("storage", "COLD");
    f.put("openDays", "QC".equals(kind) || "REAGENT".equals(kind) ? 30 : null);
    f.put("askLevel", ask);
    f.put("keepLevel", keep);
    f.put("storeMin", 0);
    f.put("gstPct", 12);
    f.put("container", "TUBE".equals(kind) ? "EDTA" : null);
    return f;
  }

  private static int addItem(Person admin, Map<String, Object> form) throws Exception {
    List<Integer> ids =
        read(
            admin.browser().post("/api/v1/lab/items", form).andExpect(status().isCreated()),
            "$[?(@.name == '" + form.get("name") + "')].id");
    return ids.getFirst();
  }

  private static int test(Person admin) throws Exception {
    String n = unique();
    Map<String, Object> t = new HashMap<>();
    t.put("code", "K" + n.substring(Math.max(0, n.length() - 8)));
    t.put("name", "Kit test " + n);
    t.put("price", "250");
    t.put("department", "Haematology");
    t.put("sampleType", "Blood (EDTA)");
    t.put("container", "EDTA");
    t.put("tatHours", 4);
    t.put("rxRequired", false);
    t.put("consentRequired", false);
    t.put("confidential", false);
    t.put("parameters", List.of(Map.of("name", "Smear", "kind", "TEXT", "expected", "Normal")));
    return read(
        admin.browser().post("/api/v1/lab/tests", t).andExpect(status().isCreated()), "$.id");
  }

  private static long patient(Person reception) throws Exception {
    Map<String, Object> f =
        Map.of(
            "fullName", "Stock Patient",
            "gender", "M",
            "age", 40,
            "mobile", "6" + String.format("%09d", Math.abs(System.nanoTime()) % 1_000_000_000L),
            "city", "Hosur");
    Integer id =
        read(
            reception
                .browser()
                .post("/api/v1/patients", Map.of("patient", f, "differentPerson", true))
                .andExpect(status().isCreated()),
            "$.id");
    return id;
  }

  /** Bills the test, draws its tube and gives the tube code. */
  private String draw(Person reception, Person lab, long patient, int test) throws Exception {
    String sid =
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
                        List.of(Map.of("tariffId", test, "qty", 1)),
                        "payment",
                        List.of(Map.of("mode", "CASH", "amount", "250"))))
                .andExpect(status().isCreated()),
            "$.lab.sid");
    int visit =
        jdbc.sql("SELECT id FROM lab_visits WHERE sid = :s")
            .param("s", sid)
            .query(Integer.class)
            .single();
    lab.browser()
        .post("/api/v1/lab/desk/visits/" + visit + "/collect", Map.of("code", sid + "-1"))
        .andExpect(status().isOk());
    lab.browser()
        .post("/api/v1/lab/desk/visits/" + visit + "/collect", Map.of("code", sid + "-1"))
        .andExpect(status().isOk());
    return sid + "-1";
  }

  private long supplier(UserAccount by, String status) {
    String gst = ("29" + unique() + "ABCDEFGHIJ").substring(0, 15);
    String name = "Supplier " + unique();
    jdbc.sql(
            "INSERT INTO suppliers (name, contact_person, phone, address, gst_number, status, created_at, created_by)"
                + " VALUES (:n, 'Ravi', '9876543210', 'Hosur', :g, :s, NOW(3), :by)")
        .param("n", name)
        .param("g", gst)
        .param("s", status)
        .param("by", by.getId())
        .update();
    return jdbc.sql("SELECT id FROM suppliers WHERE name = :n")
        .param("n", name)
        .query(Long.class)
        .single();
  }

  /** Supplier to store by goods receipt, then asked, issued and confirmed. */
  private void supply(Person store, Person lab, int item, int qty, LocalDate expiry)
      throws Exception {
    String n = unique();
    long supplier = supplier(store.user(), "ACTIVE");
    Map<String, Object> line = new HashMap<>();
    line.put("itemId", item);
    line.put("batchNo", "LOT" + n);
    line.put("expiryDate", expiry.toString());
    line.put("invoiceQty", qty);
    line.put("receivedQty", qty);
    line.put("rate", "2.00");
    store
        .browser()
        .post(
            "/api/v1/store/grns",
            Map.of(
                "supplierId",
                supplier,
                "invoiceNo",
                "INV-" + n,
                "invoiceDate",
                LocalDate.now().minusDays(1).toString(),
                "docsNote",
                "Invoice copy with the delivery",
                "lines",
                List.of(line)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("POSTED"));
    int request =
        read(
            lab.browser()
                .post(
                    "/api/v1/store/requests",
                    Map.of(
                        "place", "LAB",
                        "lines", List.of(Map.of("itemId", item, "qty", qty)),
                        "note", ""))
                .andExpect(status().isCreated()),
            "$.id");
    store
        .browser()
        .post(
            "/api/v1/store/requests/" + request + "/issue",
            Map.of(
                "lines", List.of(Map.of("itemId", item, "qty", qty)), "note", "", "receiver", ""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ISSUED"));
    lab.browser()
        .post("/api/v1/store/requests/" + request + "/receive", Map.of("lines", List.of()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("RECEIVED"));
  }

  private static double shelf(Person p, int item, String field) throws Exception {
    List<Number> v =
        read(
            p.browser().get("/api/v1/lab/stock").andExpect(status().isOk()),
            "$[?(@.item.id == " + item + ")]." + field);
    return v.getFirst().doubleValue();
  }

  private BigDecimal ledger(int item) {
    return jdbc.sql(
            "SELECT COALESCE(SUM(s.qty), 0) FROM stock_balances s JOIN stock_locations l"
                + " ON l.id = s.location_id WHERE l.code = 'LAB' AND s.item_id = :i")
        .param("i", item)
        .query(BigDecimal.class)
        .single();
  }

  @Test
  void aTestIsNeverStoppedByTheRecordAndADeliverySettlesWhatWasUsed() throws Exception {
    Person admin = person("ADMIN");
    Person reception = person("RECEPTION");
    Person lab = person("LAB");
    Person store = person("STORE_INCHARGE");
    reception
        .browser()
        .post("/api/v1/shifts", Map.of("slotName", "Morning", "count", Map.of(500, 2)))
        .andExpect(status().isCreated());
    int kit = addItem(admin, itemForm("CBC reagent " + unique(), "REAGENT", 48, 60));
    int test = test(admin);
    admin
        .browser()
        .put(
            "/api/v1/lab/tests/" + test + "/kits",
            Map.of("kits", List.of(Map.of("itemId", kit, "qty", 1.5))))
        .andExpect(status().isOk());
    long patient = patient(reception);

    String tube = draw(reception, lab, patient, test);
    assertThat(shelf(lab, kit, "qty")).isEqualTo(-1.5);
    assertThat(shelf(lab, kit, "unrecorded")).isEqualTo(1.5);
    assertThat(ledger(kit)).isEqualByComparingTo("0");

    supply(store, lab, kit, 50, LocalDate.now().plusYears(1));
    assertThat(shelf(lab, kit, "qty")).isEqualTo(48.5);
    draw(reception, lab, patient, test);
    assertThat(ledger(kit)).isEqualByComparingTo("47");
    assertThat(shelf(lab, kit, "unrecorded")).isZero();
    assertThat(notices("LAB_STOCK_LOW", kit)).isEqualTo(1L);

    lab.browser()
        .post("/api/v1/lab/samples/reject", Map.of("code", tube, "reason", "Haemolysed"))
        .andExpect(status().isOk());
    assertThat(ledger(kit)).isEqualByComparingTo("47");
    Person owner = person("SUPER_ADMIN");
    String day = "?from=" + LocalDate.now().minusDays(1) + "&to=" + LocalDate.now().plusDays(1);
    lab.browser().get("/api/v1/lab/stock/used-vs-billed" + day).andExpect(status().isForbidden());
    ResultActions used =
        owner.browser().get("/api/v1/lab/stock/used-vs-billed" + day).andExpect(status().isOk());
    String row = "$[?(@.itemId == " + kit + ")].";
    assertThat(LabStockIT.<List<Number>>read(used, row + "totals.billed").getFirst().doubleValue())
        .isEqualTo(3.0);
    assertThat(LabStockIT.<List<Number>>read(used, row + "totals.run").getFirst().doubleValue())
        .isEqualTo(1.5);
    assertThat(LabStockIT.<List<Number>>read(used, row + "totals.repeat").getFirst().doubleValue())
        .isEqualTo(1.5);
    assertThat(LabStockIT.<List<Number>>read(used, row + "unexplained").getFirst().doubleValue())
        .isZero();
  }

  private long notices(String type, long ref) {
    return jdbc.sql("SELECT COUNT(*) FROM notifications WHERE type = :t AND ref_id = :r")
        .param("t", type)
        .param("r", Long.toString(ref))
        .query(Long.class)
        .single();
  }

  @Test
  void aBlindCountSetsTheRecordAndAShortageGoesToTheOwner() throws Exception {
    Person admin = person("ADMIN");
    Person lab = person("LAB");
    Person store = person("STORE_INCHARGE");
    Person owner = person("SUPER_ADMIN");
    int kit = addItem(admin, itemForm("Dengue card " + unique(), "CARD", 5, 60));
    int qc = addItem(admin, itemForm("QC vial " + unique(), "QC", 1, 10));
    int never = addItem(admin, itemForm("Never sent " + unique(), "STRIP", 1, 10));
    supply(store, lab, kit, 40, LocalDate.now().plusYears(1));
    supply(store, lab, qc, 5, LocalDate.now().plusYears(1));

    lab.browser()
        .post("/api/v1/lab/stock/use", Map.of("itemId", kit, "qty", 41, "kind", "QC"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STOCK_SHORT"));
    lab.browser()
        .post("/api/v1/lab/stock/use", Map.of("itemId", kit, "qty", 2, "kind", "WASTAGE"))
        .andExpect(jsonPath("$.code").value("STOCK_NOTE"));
    lab.browser()
        .post(
            "/api/v1/lab/stock/use",
            Map.of("itemId", kit, "qty", 2, "kind", "WASTAGE", "note", "Dropped"))
        .andExpect(status().isOk());
    lab.browser()
        .post("/api/v1/lab/stock/items/" + qc + "/open", Map.of())
        .andExpect(status().isOk());
    assertThat(ledger(qc)).isEqualByComparingTo("4");
    lab.browser()
        .post("/api/v1/lab/stock/items/" + kit + "/open", Map.of())
        .andExpect(jsonPath("$.code").value("STOCK_NOT_OPENED"));
    admin
        .browser()
        .post("/api/v1/lab/stock/use", Map.of("itemId", kit, "qty", 1, "kind", "QC"))
        .andExpect(status().isForbidden());

    lab.browser()
        .post("/api/v1/lab/stock/counts", counted(kit, 37))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.status == 'SUBMITTED')]").isEmpty());
    assertThat(ledger(kit)).isEqualByComparingTo("37");
    ResultActions counts =
        lab.browser().post("/api/v1/lab/stock/counts", counted(kit, 30)).andExpect(status().isOk());
    assertThat(ledger(kit)).isEqualByComparingTo("30");
    List<Integer> waiting = read(counts, "$[?(@.status == 'SUBMITTED')].id");
    assertThat(waiting).hasSize(1);
    assertThat(notices("LAB_COUNT_SHORT", waiting.getFirst())).isEqualTo(1L);
    String review = "/api/v1/lab/stock/counts/" + waiting.getFirst() + "/review";
    lab.browser().post(review, Map.of("note", "ok")).andExpect(status().isForbidden());
    owner.browser().post(review, Map.of("note", "Asked the team")).andExpect(status().isOk());
    owner
        .browser()
        .post(review, Map.of("note", "Again"))
        .andExpect(jsonPath("$.code").value("COUNT_REVIEWED"));

    lab.browser().post("/api/v1/lab/stock/counts", counted(kit, 0)).andExpect(status().isOk());
    lab.browser().post("/api/v1/lab/stock/counts", counted(kit, 3)).andExpect(status().isOk());
    assertThat(ledger(kit)).isEqualByComparingTo("3");
    lab.browser()
        .post("/api/v1/lab/stock/counts", counted(never, 3))
        .andExpect(jsonPath("$.code").value("COUNT_NO_LOT"));
  }

  private static Map<String, Object> counted(int item, int qty) {
    return Map.of("lines", List.of(Map.of("itemId", item, "qty", qty)));
  }

  @Test
  void labItemsAndLabStockStayInTheLab() throws Exception {
    Person admin = person("ADMIN");
    Person lab = person("LAB");
    Person store = person("STORE_INCHARGE");
    Map<String, Object> form = itemForm("EDTA tube " + unique(), "TUBE", 5, 5);
    admin
        .browser()
        .post("/api/v1/lab/items", form)
        .andExpect(status().isUnprocessableContent())
        .andExpect(
            jsonPath("$.message").value(org.hamcrest.Matchers.containsString("more than ask")));
    form.put("keepLevel", 100);
    int tube = addItem(admin, form);
    lab.browser().post("/api/v1/lab/items", form).andExpect(status().isForbidden());
    String q = form.get("name").toString().split(" ")[2];
    store.browser().get("/api/v1/store/items?q=" + q).andExpect(jsonPath("$.length()").value(0));
    store
        .browser()
        .get("/api/v1/store/items?receiving=true&q=" + q)
        .andExpect(jsonPath("$[0].id").value(tube));

    supply(store, lab, tube, 10, LocalDate.now().plusDays(200));
    jdbc.sql("UPDATE batches SET expiry_date = :d WHERE item_id = :i")
        .param("d", LocalDate.now().minusDays(1))
        .param("i", tube)
        .update();
    assertThat(shelf(lab, tube, "qty")).isZero();
    long batch =
        jdbc.sql("SELECT id FROM batches WHERE item_id = :i")
            .param("i", tube)
            .query(Long.class)
            .single();
    String discard = "/api/v1/lab/stock/items/" + tube + "/lots/" + batch + "/discard";
    lab.browser().post(discard, Map.of()).andExpect(status().isOk());
    assertThat(ledger(tube)).isEqualByComparingTo("0");
    lab.browser().post(discard, Map.of()).andExpect(jsonPath("$.code").value("STOCK_LOT"));
  }
}
