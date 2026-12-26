package com.nallam.hms.store;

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
 * Phase 5 store "done when": stock comes in by bill, goes to the pharmacy, is corrected with
 * approval.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class StoreIT {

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

  private static String unique() {
    return Long.toString(System.nanoTime(), 36).toUpperCase(java.util.Locale.ROOT);
  }

  private long item(UserAccount by, String type, String reorder) {
    String name = "StoreTest " + unique();
    jdbc.sql(
            "INSERT INTO items (item_type, brand_name, name_key, unit, gst_pct, reorder_level, created_at, created_by)"
                + " VALUES (:t, :n, :k, 'TAB', 12, :r, NOW(3), :by)")
        .param("t", type)
        .param("n", name)
        .param("k", name.toLowerCase(java.util.Locale.ROOT))
        .param("r", new BigDecimal(reorder))
        .param("by", by.getId())
        .update();
    return jdbc.sql("SELECT id FROM items WHERE brand_name = :n")
        .param("n", name)
        .query(Long.class)
        .single();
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

  private static Map<String, Object> line(
      long item, String batch, String expiry, int inv, int rec, String rate) {
    Map<String, Object> l = new HashMap<>();
    l.put("itemId", item);
    l.put("batchNo", batch);
    l.put("expiryDate", expiry);
    l.put("invoiceQty", inv);
    l.put("receivedQty", rec);
    l.put("rate", rate);
    l.put("mrp", "5.00");
    return l;
  }

  private static Map<String, Object> grn(
      long supplier, String invoice, List<Map<String, Object>> lines) {
    return Map.of(
        "supplierId", supplier,
        "invoiceNo", invoice,
        "invoiceDate", LocalDate.now().minusDays(1).toString(),
        "docsNote", "Invoice copy with the delivery",
        "lines", lines);
  }

  private static <T> T read(ResultActions r, String path) throws Exception {
    return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
  }

  private BigDecimal qtyAt(String place, long item) {
    return jdbc.sql(
            "SELECT COALESCE(SUM(s.qty), 0) FROM stock_balances s JOIN stock_locations l ON l.id = s.location_id"
                + " WHERE l.code = :p AND s.item_id = :i")
        .param("p", place)
        .param("i", item)
        .query(BigDecimal.class)
        .single();
  }

  @Test
  void stockComesInByBillGoesToThePharmacyAndIsCorrectedOnlyWithApproval() throws Exception {
    Person store = person("STORE_INCHARGE");
    Person admin = person("ADMIN");
    long med = item(store.user(), "MEDICINE", "20");
    long sup = supplier(store.user(), "ACTIVE");
    String expiry = LocalDate.now().plusYears(2).toString();

    ResultActions posted =
        store
            .browser()
            .post(
                "/api/v1/store/grns",
                grn(sup, "INV-" + unique(), List.of(line(med, "pcm01", expiry, 100, 100, "2.00"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("POSTED"))
            .andExpect(
                jsonPath("$.grnNo")
                    .value(org.hamcrest.Matchers.matchesPattern("GRN-\\d{4}-\\d{4}")))
            .andExpect(jsonPath("$.lines[0].batchNo").value("PCM01"))
            .andExpect(jsonPath("$.lines[0].gstAmount").value(24.0))
            .andExpect(jsonPath("$.total").value(224.0));
    String invoice = read(posted, "$.invoiceNo");
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("100");
    store
        .browser()
        .post(
            "/api/v1/store/grns",
            grn(sup, invoice, List.of(line(med, "pcm01", expiry, 1, 1, "2.00"))))
        .andExpect(status().isConflict());

    ResultActions shelf =
        store.browser().get("/api/v1/store/shelf/CENTRAL_STORE").andExpect(status().isOk());
    List<Integer> batchIds = read(shelf, "$.items[?(@.itemId == " + med + ")].batches[0].batchId");
    long batch = batchIds.getFirst();
    List<Integer> suggested =
        read(store.browser().get("/api/v1/store/transfers/suggestions"), "$[*].itemId");
    assertThat(suggested).contains((int) med);

    store
        .browser()
        .post(
            "/api/v1/store/transfers",
            Map.of("lines", List.of(Map.of("batchId", batch, "qty", 101))))
        .andExpect(status().isUnprocessableContent());
    store
        .browser()
        .post(
            "/api/v1/store/transfers",
            Map.of("lines", List.of(Map.of("batchId", batch, "qty", 30))))
        .andExpect(status().isCreated())
        .andExpect(
            jsonPath("$.transferNo")
                .value(org.hamcrest.Matchers.matchesPattern("TRF-\\d{4}-\\d{4}")));
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("70");
    assertThat(qtyAt("PHARMACY", med)).isEqualByComparingTo("30");

    ResultActions raised =
        store
            .browser()
            .post(
                "/api/v1/store/corrections",
                Map.of(
                    "place",
                    "CENTRAL_STORE",
                    "batchId",
                    batch,
                    "physicalQty",
                    65,
                    "reason",
                    "DAMAGED",
                    "description",
                    "Strip torn"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING"));
    int adjId = read(raised, "$.id");
    store
        .browser()
        .post(
            "/api/v1/store/corrections",
            Map.of(
                "place",
                "PHARMACY",
                "batchId",
                batch,
                "physicalQty",
                1,
                "reason",
                "LOST",
                "description",
                "x"))
        .andExpect(status().isForbidden());
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("70");

    ResultActions inbox = admin.browser().get("/api/v1/approvals");
    List<Integer> ids =
        read(inbox, "$.items[?(@.refId == " + adjId + " && @.refType == 'ADJUSTMENT')].id");
    admin
        .browser()
        .post("/api/v1/approvals/" + ids.getFirst() + "/approve", Map.of("version", 0))
        .andExpect(status().isNoContent());
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("65");

    String today = LocalDate.now(clock).toString();
    store
        .browser()
        .get("/api/v1/store/history?from=" + today + "&to=" + today + "&itemId=" + med)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(4));
    assertThat(
            jdbc.sql("SELECT SUM(qty_in) - SUM(qty_out) FROM stock_movements WHERE item_id = :i")
                .param("i", med)
                .query(BigDecimal.class)
                .single())
        .isEqualByComparingTo("95");
    store.browser().get("/api/v1/audit-logs/chain").andExpect(status().isForbidden());
  }

  @Test
  void aBillWithExceptionsWaitsForTheOwner() throws Exception {
    Person store = person("STORE_INCHARGE");
    Person owner = person("SUPER_ADMIN");
    long med = item(store.user(), "MEDICINE", "0");
    long sup = supplier(store.user(), "ACTIVE");
    String shortDated = LocalDate.now().plusDays(10).toString();

    ResultActions made =
        store
            .browser()
            .post(
                "/api/v1/store/grns",
                grn(sup, "INV-" + unique(), List.of(line(med, "sd1", shortDated, 50, 50, "3.00"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
            .andExpect(
                jsonPath("$.exceptions")
                    .value(org.hamcrest.Matchers.containsString("short-dated")));
    int grnId = read(made, "$.id");
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("0");

    ResultActions inbox = owner.browser().get("/api/v1/approvals");
    List<Integer> ids =
        read(inbox, "$.items[?(@.refId == " + grnId + " && @.refType == 'GRN')].id");
    owner
        .browser()
        .post("/api/v1/approvals/" + ids.getFirst() + "/approve", Map.of("version", 0))
        .andExpect(status().isNoContent());
    store
        .browser()
        .get("/api/v1/store/grns/" + grnId)
        .andExpect(jsonPath("$.status").value("POSTED"));
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("50");
    owner.browser().get("/api/v1/audit-logs/chain").andExpect(jsonPath("$.verified").value(true));
  }

  @Test
  void aReceivedInvoiceIsKnownAndFreeGoodsAreNotALastPrice() throws Exception {
    Person store = person("STORE_INCHARGE");
    long med = item(store.user(), "MEDICINE", "0");
    long sup = supplier(store.user(), "ACTIVE");
    String expiry = LocalDate.now().plusYears(2).toString();
    String invoice = "INV-" + unique();
    String check = "/api/v1/store/grns/invoice-check?supplierId=" + sup + "&invoiceNo=" + invoice;
    store.browser().get(check).andExpect(jsonPath("$.received").value(false));
    store
        .browser()
        .post(
            "/api/v1/store/grns", grn(sup, invoice, List.of(line(med, "f1", expiry, 9, 9, "2.00"))))
        .andExpect(status().isCreated());
    store.browser().get(check).andExpect(jsonPath("$.received").value(true));
    store
        .browser()
        .post(
            "/api/v1/store/grns",
            grn(sup, "INV-" + unique(), List.of(line(med, "f2", expiry, 9, 9, "0"))))
        .andExpect(status().isCreated());
    store
        .browser()
        .get("/api/v1/store/items/prices?ids=" + med)
        .andExpect(jsonPath("$[0].lastRate").value(2.0));
    person("DOCTOR").browser().get(check).andExpect(status().isForbidden());
  }

  @Test
  void aWrongBillTotalIsOnlyMarkedAndTheLastPriceComesFromPostedBills() throws Exception {
    Person store = person("STORE_INCHARGE");
    long med = item(store.user(), "MEDICINE", "0");
    long sup = supplier(store.user(), "ACTIVE");
    String expiry = LocalDate.now().plusYears(2).toString();
    String prices = "/api/v1/store/items/prices?ids=" + med;
    store
        .browser()
        .get(prices)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].gstPct").value(12.0))
        .andExpect(jsonPath("$[0].lastRate").isEmpty());

    Map<String, Object> bill =
        new HashMap<>(
            grn(sup, "INV-" + unique(), List.of(line(med, "p1", expiry, 100, 95, "2.00"))));
    bill.put("billTotal", "1224.00");
    ResultActions made =
        store
            .browser()
            .post("/api/v1/store/grns", bill)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("POSTED"))
            .andExpect(jsonPath("$.total").value(212.8))
            .andExpect(jsonPath("$.billTotal").value(1224.0))
            .andExpect(jsonPath("$.billDiff").value(1000.0));
    int id = read(made, "$.id");
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("95");
    // Other tests move the shared clock forward, so the bill may be dated days ahead.
    String later = LocalDate.now().plusDays(60).toString();
    store
        .browser()
        .get("/api/v1/store/grns?from=" + LocalDate.now().minusDays(1) + "&to=" + later)
        .andExpect(jsonPath("$[?(@.id == " + id + ")].billDiff").value(1000.0));

    String shortDated = LocalDate.now().plusDays(10).toString();
    store
        .browser()
        .post(
            "/api/v1/store/grns",
            grn(sup, "INV-" + unique(), List.of(line(med, "p2", shortDated, 10, 10, "9.00"))))
        .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
        .andExpect(jsonPath("$.billDiff").isEmpty());
    store.browser().get(prices).andExpect(jsonPath("$[0].lastRate").value(2.0));
    store
        .browser()
        .post(
            "/api/v1/store/grns",
            grn(sup, "INV-" + unique(), List.of(line(med, "p3", expiry, 10, 10, "2.50"))))
        .andExpect(status().isCreated());
    store
        .browser()
        .get(prices)
        .andExpect(jsonPath("$[0].lastRate").value(2.5))
        .andExpect(
            jsonPath("$[0].lastSupplier").value(org.hamcrest.Matchers.startsWith("Supplier")));
    person("RECEPTION").browser().get(prices).andExpect(status().isForbidden());
  }

  @Test
  void otherRolesCannotReceiveOrMoveStock() throws Exception {
    Person reception = person("RECEPTION");
    reception.browser().get("/api/v1/store/shelf/CENTRAL_STORE").andExpect(status().isForbidden());
    reception
        .browser()
        .post("/api/v1/store/transfers", Map.of("lines", List.of(Map.of("batchId", 1, "qty", 1))))
        .andExpect(status().isForbidden());
    reception
        .browser()
        .post("/api/v1/store/grns", grn(1, "X", List.of(line(1, "B", "2030-01-01", 1, 1, "1"))))
        .andExpect(status().isForbidden());
  }

  /** Production, like this test, does not call itself staging, so the address must not exist. */
  @Test
  void clearingTestStockDoesNotExistOutsideStaging() throws Exception {
    Person owner = person("SUPER_ADMIN");
    owner.browser().get("/api/v1/store/test-data").andExpect(status().isNotFound());
    owner
        .browser()
        .post("/api/v1/store/test-data/clear", Map.of("itemsToo", true))
        .andExpect(status().isNotFound());
  }

  private long placeId(String code) {
    return jdbc.sql("SELECT id FROM stock_locations WHERE code = :c")
        .param("c", code)
        .query(Long.class)
        .single();
  }

  @Test
  void aWardAsksTheStoreGivesLessTheWardFindsItShortAndUsesWhatArrived() throws Exception {
    Person store = person("STORE_INCHARGE");
    Person owner = person("SUPER_ADMIN");
    Person nurse = person("NURSE");
    Person reception = person("RECEPTION");
    long med = item(store.user(), "MEDICINE", "0");
    long sup = supplier(store.user(), "ACTIVE");
    store
        .browser()
        .post(
            "/api/v1/store/grns",
            grn(
                sup,
                "INV-" + unique(),
                List.of(
                    line(med, "w1", LocalDate.now().plusYears(1).toString(), 100, 100, "4.00"))))
        .andExpect(status().isCreated());
    owner
        .browser()
        .post(
            "/api/v1/masters/stock-locations/" + placeId("WARDS") + "/staff",
            Map.of("userId", nurse.user().getId()))
        .andExpect(status().isOk());

    List<String> mine = read(nurse.browser().get("/api/v1/store/my-places"), "$[*].code");
    assertThat(mine).contains("WARDS");
    reception
        .browser()
        .post(
            "/api/v1/store/requests",
            Map.of("place", "WARDS", "lines", List.of(Map.of("itemId", med, "qty", 5))))
        .andExpect(status().isForbidden());
    nurse
        .browser()
        .post(
            "/api/v1/store/requests",
            Map.of(
                "place",
                "WARDS",
                "lines",
                List.of(Map.of("itemId", med, "qty", 5), Map.of("itemId", med, "qty", 1))))
        .andExpect(status().isUnprocessableContent());
    ResultActions asked =
        nurse
            .browser()
            .post(
                "/api/v1/store/requests",
                Map.of("place", "WARDS", "lines", List.of(Map.of("itemId", med, "qty", 20))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("REQUESTED"));
    int id = read(asked, "$.id");

    store
        .browser()
        .post(
            "/api/v1/store/requests/" + id + "/issue",
            Map.of("lines", List.of(Map.of("itemId", med, "qty", 15))))
        .andExpect(status().isUnprocessableContent());
    ResultActions issued =
        store
            .browser()
            .post(
                "/api/v1/store/requests/" + id + "/issue",
                Map.of(
                    "lines",
                    List.of(Map.of("itemId", med, "qty", 15)),
                    "note",
                    "Only 15 spare today"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ISSUED"));
    int batch = read(issued, "$.issued[0].batchId");
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("85");
    assertThat(qtyAt("IN_TRANSIT", med)).isEqualByComparingTo("15");
    assertThat(qtyAt("WARDS", med)).isEqualByComparingTo("0");

    nurse
        .browser()
        .post(
            "/api/v1/store/requests/" + id + "/receive",
            Map.of("lines", List.of(Map.of("batchId", batch, "qty", 12))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SHORT"));
    assertThat(qtyAt("WARDS", med)).isEqualByComparingTo("12");
    store
        .browser()
        .post(
            "/api/v1/store/requests/" + id + "/resolve",
            Map.of("found", true, "note", "Box left on the trolley"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("RESOLVED"));
    assertThat(qtyAt("IN_TRANSIT", med)).isEqualByComparingTo("0");
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("88");

    nurse
        .browser()
        .post(
            "/api/v1/store/places/WARDS/use", Map.of("batchId", batch, "qty", 2, "kind", "DAMAGED"))
        .andExpect(status().isUnprocessableContent());
    nurse
        .browser()
        .post(
            "/api/v1/store/places/WARDS/use",
            Map.of("batchId", batch, "qty", 2, "kind", "PATIENT", "note", "Bed 4"))
        .andExpect(status().isOk());
    nurse
        .browser()
        .post(
            "/api/v1/store/places/WARDS/return",
            Map.of("batchId", batch, "qty", 5, "note", "Not needed"))
        .andExpect(status().isOk());
    assertThat(qtyAt("WARDS", med)).isEqualByComparingTo("5");
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("93");

    store
        .browser()
        .post("/api/v1/store/batches/" + batch + "/quarantine", Map.of("reason", "Supplier recall"))
        .andExpect(status().isOk());
    store
        .browser()
        .post(
            "/api/v1/store/transfers", Map.of("lines", List.of(Map.of("batchId", batch, "qty", 1))))
        .andExpect(status().isUnprocessableContent());
    store
        .browser()
        .post("/api/v1/store/batches/" + batch + "/write-off")
        .andExpect(status().isUnprocessableContent());
    store
        .browser()
        .post(
            "/api/v1/store/batches/" + batch + "/supplier-return",
            Map.of("reason", "Recall", "qty", 93))
        .andExpect(status().isOk());
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("0");
    assertThat(
            jdbc.sql("SELECT SUM(qty_in) - SUM(qty_out) FROM stock_movements WHERE item_id = :i")
                .param("i", med)
                .query(BigDecimal.class)
                .single())
        .isEqualByComparingTo("5");
  }

  @Test
  void oneBatchNumberWithTwoExpiriesStaysTwoBatches() throws Exception {
    Person store = person("STORE_INCHARGE");
    Person owner = person("SUPER_ADMIN");
    long med = item(store.user(), "MEDICINE", "20");
    String good = LocalDate.now().plusYears(2).toString();
    String expired = LocalDate.now().minusDays(5).toString();
    int waitingBefore = read(shelf(store, "CENTRAL_STORE"), "$.waitingBills");

    int grnId =
        read(
            store
                .browser()
                .post(
                    "/api/v1/store/grns",
                    grn(
                        supplier(store.user(), "ACTIVE"),
                        "INV-" + unique(),
                        List.of(
                            line(med, "SAME1", good, 10, 10, "3.00"),
                            line(med, "SAME1", expired, 100, 100, "2.00"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL")),
            "$.id");
    assertThat((int) read(shelf(store, "CENTRAL_STORE"), "$.waitingBills"))
        .isEqualTo(waitingBefore + 1);
    assertThat(openNotices(grnId)).isEqualTo(1);

    List<Integer> ids =
        read(
            owner.browser().get("/api/v1/approvals"),
            "$.items[?(@.refId == " + grnId + " && @.refType == 'GRN')].id");
    owner
        .browser()
        .post("/api/v1/approvals/" + ids.getFirst() + "/approve", Map.of("version", 0))
        .andExpect(status().isNoContent());
    assertThat(openNotices(grnId)).isZero();

    ResultActions after = shelf(store, "CENTRAL_STORE");
    assertThat((int) read(after, "$.waitingBills")).isEqualTo(waitingBefore);
    String mine = "$.items[?(@.itemId == " + med + ")]";
    after
        .andExpect(jsonPath(mine + ".batches.length()").value(2))
        .andExpect(jsonPath(mine + ".qty").value(110.0))
        .andExpect(jsonPath(mine + ".usable").value(10.0))
        .andExpect(jsonPath(mine + ".low").value(true))
        .andExpect(jsonPath(mine + ".expired").value(true));

    long bad = batchOf(med, expired);
    long fine = batchOf(med, good);
    store
        .browser()
        .post("/api/v1/store/transfers", Map.of("lines", List.of(Map.of("batchId", bad, "qty", 1))))
        .andExpect(status().isUnprocessableContent());
    store
        .browser()
        .post(
            "/api/v1/store/transfers", Map.of("lines", List.of(Map.of("batchId", fine, "qty", 11))))
        .andExpect(status().isUnprocessableContent());
    store
        .browser()
        .get("/api/v1/store/transfers/suggestions")
        .andExpect(jsonPath("$[?(@.itemId == " + med + ")].storeQty").value(10.0));
  }

  @Test
  void aStoppedItemStaysOnTheShelfWhileItHasStock() throws Exception {
    Person store = person("STORE_INCHARGE");
    long med = item(store.user(), "MEDICINE", "0");
    String expiry = LocalDate.now().plusYears(2).toString();
    store
        .browser()
        .post(
            "/api/v1/store/grns",
            grn(
                supplier(store.user(), "ACTIVE"),
                "INV-" + unique(),
                List.of(line(med, "STOP1", expiry, 40, 40, "3.00"))))
        .andExpect(jsonPath("$.status").value("POSTED"));
    long empty = item(store.user(), "MEDICINE", "0");
    jdbc.sql("UPDATE items SET active = FALSE WHERE id IN (:a, :b)")
        .param("a", med)
        .param("b", empty)
        .update();
    shelf(store, "CENTRAL_STORE")
        .andExpect(jsonPath("$.items[?(@.itemId == " + med + ")].qty").value(40.0))
        .andExpect(jsonPath("$.items[?(@.itemId == " + med + ")].active").value(false))
        .andExpect(jsonPath("$.items[?(@.itemId == " + empty + ")]").isEmpty());
    store
        .browser()
        .get("/api/v1/store/insights")
        .andExpect(jsonPath("$.byType[?(@.key == 'OTHER')]").isEmpty());
  }

  private ResultActions shelf(Person p, String place) throws Exception {
    return p.browser().get("/api/v1/store/shelf/" + place).andExpect(status().isOk());
  }

  private long batchOf(long item, String expiry) {
    return jdbc.sql("SELECT id FROM batches WHERE item_id = :i AND expiry_date = :e")
        .param("i", item)
        .param("e", expiry)
        .query(Long.class)
        .single();
  }

  private int openNotices(int grnId) {
    return jdbc.sql(
            "SELECT COUNT(*) FROM notifications WHERE type = 'GRN_WAITING' AND ref_id = :r AND closed_at IS NULL")
        .param("r", Integer.toString(grnId))
        .query(Integer.class)
        .single();
  }

  @Test
  void aDraftIsKeptForItsMakerAndDocumentsAttachWithoutTouchingStock() throws Exception {
    Person store = person("STORE_INCHARGE");
    Person other = person("STORE_INCHARGE");
    ResultActions saved =
        store
            .browser()
            .post(
                "/api/v1/store/grn-drafts",
                Map.of("title", "Hosur Pharma INV-9", "payload", "{\"rows\":[1,2]}"))
            .andExpect(status().isCreated());
    int draft = read(saved, "$.id");
    store
        .browser()
        .put("/api/v1/store/grn-drafts/" + draft, Map.of("title", "x", "payload", "not json"))
        .andExpect(status().isUnprocessableContent());
    other.browser().delete("/api/v1/store/grn-drafts/" + draft).andExpect(status().isNotFound());
    List<Integer> mine = read(store.browser().get("/api/v1/store/grn-drafts"), "$[*].id");
    assertThat(mine).containsExactly(draft);
    store.browser().delete("/api/v1/store/grn-drafts/" + draft).andExpect(status().isNoContent());

    long med = item(store.user(), "MEDICINE", "0");
    long sup = supplier(store.user(), "ACTIVE");
    ResultActions posted =
        store
            .browser()
            .post(
                "/api/v1/store/grns",
                grn(
                    sup,
                    "INV-" + unique(),
                    List.of(
                        line(med, "d1", LocalDate.now().plusYears(1).toString(), 10, 10, "1.00"))))
            .andExpect(status().isCreated());
    int grnId = read(posted, "$.id");
    byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
    store
        .browser()
        .upload("/api/v1/store/grns/" + grnId + "/documents?kind=INVOICE", "invoice.png", png)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].kind").value("INVOICE"));
    assertThat(qtyAt("CENTRAL_STORE", med)).isEqualByComparingTo("10");
    store
        .browser()
        .get("/api/v1/store/insights")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stockValue").exists());
  }
}
