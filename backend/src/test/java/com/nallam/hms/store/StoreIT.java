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
}
