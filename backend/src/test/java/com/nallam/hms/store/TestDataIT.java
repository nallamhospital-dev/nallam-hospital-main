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

/** Staging's "clear test stock" (D-060): empties what is untouched, keeps whatever was used. */
@SpringBootTest(properties = "hms.deployment.environment=STAGING")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class TestDataIT {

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

  private long count(String sql, Object id) {
    return jdbc.sql(sql).param("id", id).query(Long.class).single();
  }

  @Test
  void clearsUntouchedStockThenItemsAndKeepsWhatWasUsed() throws Exception {
    long auditedBefore =
        count("SELECT COUNT(*) FROM audit_logs WHERE action = :id", "TEST_STOCK_CLEARED");
    Person store = person("STORE_INCHARGE");
    long untouched = item(store.user(), "MEDICINE", "0");
    long sent = item(store.user(), "MEDICINE", "0");
    long sup = supplier(store.user(), "ACTIVE");
    String expiry = LocalDate.now().plusYears(2).toString();
    ResultActions mixed =
        store
            .browser()
            .post(
                "/api/v1/store/grns",
                grn(
                    sup,
                    "INV-" + unique(),
                    List.of(
                        line(untouched, "A1", expiry, 100, 100, "2.00"),
                        line(sent, "B1", expiry, 50, 50, "4.00"))))
            .andExpect(status().isCreated());
    int mixedId = read(mixed, "$.id");
    ResultActions whole =
        store
            .browser()
            .post(
                "/api/v1/store/grns",
                grn(sup, "INV-" + unique(), List.of(line(untouched, "A2", expiry, 10, 10, "2.00"))))
            .andExpect(status().isCreated());
    int wholeId = read(whole, "$.id");
    long batch = count("SELECT id FROM batches WHERE item_id = :id", sent);
    store
        .browser()
        .post(
            "/api/v1/store/transfers", Map.of("lines", List.of(Map.of("batchId", batch, "qty", 5))))
        .andExpect(status().isCreated());

    store
        .browser()
        .get("/api/v1/store/test-data")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").value(1))
        .andExpect(jsonPath("$.batches").value(2))
        .andExpect(jsonPath("$.receipts").value(2))
        .andExpect(jsonPath("$.kept.length()").value(1))
        .andExpect(jsonPath("$.kept[0].reason").value("sent to another place"));

    store
        .browser()
        .post("/api/v1/store/test-data/clear", Map.of("itemsToo", false))
        .andExpect(status().isOk());
    assertThat(qtyAt("CENTRAL_STORE", untouched)).isZero();
    assertThat(count("SELECT COUNT(*) FROM items WHERE id = :id", untouched)).isOne();
    assertThat(count("SELECT COUNT(*) FROM grns WHERE id = :id", wholeId)).isZero();
    assertThat(qtyAt("CENTRAL_STORE", sent)).isEqualByComparingTo("45");
    assertThat(
            jdbc.sql("SELECT total FROM grns WHERE id = :id")
                .param("id", mixedId)
                .query(BigDecimal.class)
                .single())
        .isEqualByComparingTo("224.00");

    store
        .browser()
        .post("/api/v1/store/test-data/clear", Map.of("itemsToo", true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").value(1));
    assertThat(count("SELECT COUNT(*) FROM items WHERE id = :id", untouched)).isZero();
    assertThat(count("SELECT COUNT(*) FROM items WHERE id = :id", sent)).isOne();
    assertThat(count("SELECT COUNT(*) FROM audit_logs WHERE action = :id", "TEST_STOCK_CLEARED"))
        .isEqualTo(auditedBefore + 2);
  }

  @Test
  void aBillWaitingForTheOwnerGoesWithItsApproval() throws Exception {
    Person store = person("STORE_INCHARGE");
    long med = item(store.user(), "MEDICINE", "0");
    String soon = LocalDate.now().plusDays(5).toString();
    ResultActions waiting =
        store
            .browser()
            .post(
                "/api/v1/store/grns",
                grn(
                    supplier(store.user(), "ACTIVE"),
                    "INV-" + unique(),
                    List.of(line(med, "S1", soon, 10, 10, "2.00"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
    int grnId = read(waiting, "$.id");
    long approval = count("SELECT approval_id FROM grns WHERE id = :id", grnId);

    store
        .browser()
        .post("/api/v1/store/test-data/clear", Map.of("itemsToo", true))
        .andExpect(status().isOk());

    assertThat(count("SELECT COUNT(*) FROM grns WHERE id = :id", grnId)).isZero();
    assertThat(count("SELECT COUNT(*) FROM approval_requests WHERE id = :id", approval)).isZero();
  }

  @Test
  void onlyTheOwnerAndTheStoreMayClear() throws Exception {
    person("SUPER_ADMIN").browser().get("/api/v1/store/test-data").andExpect(status().isOk());
    for (String role : List.of("ADMIN", "PHARMACY_STAFF", "RECEPTION", "BILLING")) {
      Person other = person(role);
      other.browser().get("/api/v1/store/test-data").andExpect(status().isForbidden());
      other
          .browser()
          .post("/api/v1/store/test-data/clear", Map.of("itemsToo", true))
          .andExpect(status().isForbidden());
    }
  }
}
