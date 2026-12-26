package com.nallam.hms.masters;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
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

/** Phase 3 "done when" (docs/modules/03-masters.md §9). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class MastersIT {

  private static final AtomicInteger SEQ = new AtomicInteger((int) (System.nanoTime() % 500));

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;
  @Autowired MutableClock clock;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;
  private final Map<String, Browser> signedIn = new ConcurrentHashMap<>();

  private TestAccounts accounts() {
    TestAccounts accounts = new TestAccounts(users, roles, passwords, tx, jdbc, clock);
    accounts.allowLoopbackNetwork();
    jdbc.sql(
            "UPDATE settings SET value = CAST('false' AS JSON)"
                + " WHERE setting_key = 'security.twoStepRequired'")
        .update();
    settingsCache.clear();
    return accounts;
  }

  private Browser as(String role) throws Exception {
    Browser existing = signedIn.get(role);
    if (existing != null) {
      return existing;
    }
    UserAccount user = accounts().create(role);
    Browser browser = new Browser(mvc);
    browser
        .openSignInPage()
        .post(
            "/api/v1/auth/login",
            Map.of("username", user.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(status().isOk());
    signedIn.put(role, browser);
    return browser;
  }

  private static <T> T read(ResultActions r, String path) throws Exception {
    return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
  }

  /** Two letters not used before in this database run. */
  private static String deptCode() {
    int n = SEQ.getAndIncrement() % 676;
    return "" + (char) ('A' + n / 26) + (char) ('A' + n % 26);
  }

  private int department() throws Exception {
    return read(
        as("SUPER_ADMIN")
            .post(
                "/api/v1/masters/departments",
                Map.of("code", deptCode(), "name", "Dept " + System.nanoTime()))
            .andExpect(status().isCreated()),
        "$.id");
  }

  private Map<String, Object> doctor(int departmentId, String feeNew) {
    Map<String, Object> d = new HashMap<>();
    d.put("name", "Dr. Kavitha Raman");
    d.put("departmentId", departmentId);
    d.put("qualification", "MBBS, MD");
    d.put("feeNew", new BigDecimal(feeNew));
    d.put("feeRevisit", new BigDecimal("200"));
    d.put("ipVisitFee", new BigDecimal("500"));
    d.put("days", List.of(1, 2, 3, 4, 5));
    d.put("start", "09:00");
    d.put("end", "13:00");
    d.put("active", true);
    d.put("version", 0);
    return d;
  }

  private int historyRows(String code) {
    return jdbc.sql(
            "SELECT COUNT(*) FROM tariff_history h JOIN tariff t ON t.id = h.tariff_id"
                + " WHERE t.code = :c")
        .param("c", code)
        .query(Integer.class)
        .single();
  }

  @Test
  void doctorFeesAreTariffRowsAndEveryChangeIsKept() throws Exception {
    int dept = department();
    ResultActions made =
        as("SUPER_ADMIN")
            .post("/api/v1/masters/doctors", doctor(dept, "350"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.feeNew").value("350.00"))
            .andExpect(jsonPath("$.days.length()").value(5));
    int id = read(made, "$.id");
    assertThat(historyRows("CON-D" + id + "-NEW")).isEqualTo(1);

    Map<String, Object> change = doctor(dept, "400");
    as("SUPER_ADMIN")
        .put("/api/v1/masters/doctors/" + id, change)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.feeNew").value("400.00"))
        .andExpect(jsonPath("$.version").value(1));
    assertThat(historyRows("CON-D" + id + "-NEW")).isEqualTo(2);
    assertThat(historyRows("CON-D" + id + "-REV")).isEqualTo(1);

    // The same form saved again with the old version is someone else's stale copy.
    as("SUPER_ADMIN").put("/api/v1/masters/doctors/" + id, change).andExpect(status().isConflict());

    // Fee changes go into the audit details; the hash chain must still verify afterwards.
    as("SUPER_ADMIN").get("/api/v1/audit-logs/chain").andExpect(jsonPath("$.verified").value(true));

    as("SUPER_ADMIN")
        .put(
            "/api/v1/masters/departments/" + dept,
            Map.of("name", "Dept " + System.nanoTime(), "active", false, "version", 0))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void onlyAccountsThatConsultCanBeLinkedAndOnlyOnce() throws Exception {
    int dept = department();
    UserAccount reception = accounts().create("RECEPTION");
    Map<String, Object> d = doctor(dept, "300");
    d.put("userId", reception.getId());
    as("SUPER_ADMIN")
        .post("/api/v1/masters/doctors", d)
        .andExpect(status().isUnprocessableContent());

    UserAccount consultant = accounts().create("DOCTOR");
    d.put("userId", consultant.getId());
    as("SUPER_ADMIN").post("/api/v1/masters/doctors", d).andExpect(status().isCreated());
    as("SUPER_ADMIN").post("/api/v1/masters/doctors", d).andExpect(status().isConflict());
  }

  @Test
  void serviceRatesKeepTheirHistoryAndFeeCodesAreReserved() throws Exception {
    String code = "XR-" + System.nanoTime() % 100000;
    Map<String, Object> s = new HashMap<>();
    s.put("code", code);
    s.put("name", "X-Ray chest PA");
    s.put("category", "INVESTIGATION");
    s.put("rate", new BigDecimal("450"));
    s.put("unit", "EACH");
    s.put("opAllowed", true);
    s.put("ipAllowed", true);
    s.put("nonPayable", false);
    s.put("active", true);
    s.put("version", 0);
    int id =
        read(
            as("SUPER_ADMIN").post("/api/v1/masters/tariff", s).andExpect(status().isCreated()),
            "$.id");
    s.put("rate", new BigDecimal("500"));
    s.put("reason", "Film price rise");
    as("SUPER_ADMIN").put("/api/v1/masters/tariff/" + id, s).andExpect(status().isOk());
    as("SUPER_ADMIN")
        .get("/api/v1/masters/tariff/" + id + "/history")
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].oldRate").value("450.00"))
        .andExpect(jsonPath("$[0].newRate").value("500.00"))
        .andExpect(jsonPath("$[0].reason").value("Film price rise"));

    s.put("code", "CON-D1-NEW");
    as("SUPER_ADMIN")
        .post("/api/v1/masters/tariff", s)
        .andExpect(status().isUnprocessableContent());
    s.put("code", code.toLowerCase(java.util.Locale.ROOT));
    as("SUPER_ADMIN").post("/api/v1/masters/tariff", s).andExpect(status().isConflict());
  }

  @Test
  void wardsKeepTheirBedsAndBedRatesCannotBeCleared() throws Exception {
    String code = "W" + System.nanoTime() % 100000;
    Map<String, Object> w = new HashMap<>();
    w.put("code", code);
    w.put("name", "Female general ward");
    w.put("category", "GENERAL");
    w.put("active", true);
    w.put("version", 0);
    int ward =
        read(
            as("SUPER_ADMIN").post("/api/v1/masters/wards", w).andExpect(status().isCreated()),
            "$.id");
    as("SUPER_ADMIN")
        .post("/api/v1/masters/wards/" + ward + "/beds", Map.of("code", code + "-1"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.beds.length()").value(1));
    w.put("active", false);
    as("SUPER_ADMIN")
        .put("/api/v1/masters/wards/" + ward, w)
        .andExpect(status().isUnprocessableContent());

    Map<String, Object> icu = new HashMap<>();
    icu.put("code", "ICU");
    icu.put("bedRate", new BigDecimal("4500"));
    icu.put("nursingRate", new BigDecimal("1500"));
    icu.put("suggestedAdvance", new BigDecimal("25000"));
    as("SUPER_ADMIN")
        .put("/api/v1/masters/bed-categories", Map.of("categories", List.of(icu)))
        .andExpect(status().isOk());
    icu.put("bedRate", null);
    as("SUPER_ADMIN")
        .put("/api/v1/masters/bed-categories", Map.of("categories", List.of(icu)))
        .andExpect(status().isUnprocessableContent());
  }

  private Map<String, Object> item(String brand, String strength) {
    Map<String, Object> i = new HashMap<>();
    i.put("itemType", "MEDICINE");
    i.put("brandName", brand);
    i.put("genericName", "Paracetamol");
    i.put("strength", strength);
    i.put("form", "Tablet");
    i.put("manufacturer", "Micro Labs");
    i.put("unit", "Tablet");
    i.put("conversion", 15);
    i.put("hsnCode", "3004");
    i.put("gstPct", new BigDecimal("12"));
    i.put("reorderLevel", new BigDecimal("100"));
    i.put("version", 0);
    return i;
  }

  @Test
  void storeKeepsTheItemListAndPharmacyOnlyReadsIt() throws Exception {
    String brand = "Dolo " + System.nanoTime();
    ResultActions made =
        as("STORE_INCHARGE")
            .post("/api/v1/masters/items", item(brand, "650 mg"))
            .andExpect(status().isCreated())
            .andExpect(
                jsonPath("$.code").value(org.hamcrest.Matchers.matchesPattern("MED-\\d{4,}")));
    as("STORE_INCHARGE")
        .post("/api/v1/masters/items", item(brand.toUpperCase(java.util.Locale.ROOT), "650  MG"))
        .andExpect(status().isConflict());
    Map<String, Object> lab = item(brand + " kit", "1");
    lab.put("itemType", "LAB");
    as("STORE_INCHARGE").post("/api/v1/masters/items", lab).andExpect(status().isBadRequest());

    as("PHARMACY_STAFF")
        .get("/api/v1/masters/items?q=" + brand.substring(5))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(1));
    as("PHARMACY_STAFF")
        .post("/api/v1/masters/items", item(brand, "500 mg"))
        .andExpect(status().isForbidden());
    as("STORE_INCHARGE").get("/api/v1/masters/doctors").andExpect(status().isForbidden());
    as("RECEPTION").get("/api/v1/masters/items").andExpect(status().isForbidden());

    int id = read(made, "$.id");
    as("STORE_INCHARGE")
        .put("/api/v1/masters/items/" + id + "/active", Map.of("active", false, "version", 0))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false));
  }

  @Test
  void theItemListSortsByAnAllowedColumnOnly() throws Exception {
    String tag = "Qsort" + System.nanoTime() % 1_000_000;
    Map<String, Object> a = item(tag + " Alpha", "10 mg");
    a.put("gstPct", new BigDecimal("18"));
    Map<String, Object> b = item(tag + " Beta", "20 mg");
    b.put("gstPct", new BigDecimal("5"));
    Map<String, Object> c = item(tag + " Gamma", "30 mg");
    c.put("gstPct", new BigDecimal("12"));
    for (Map<String, Object> each : List.of(a, b, c)) {
      as("STORE_INCHARGE").post("/api/v1/masters/items", each).andExpect(status().isCreated());
    }
    String list = "/api/v1/masters/items?q=" + tag + "&sort=";
    assertThat(brands(as("PHARMACY_STAFF").get(list + "item,desc")))
        .containsExactly(tag + " Gamma", tag + " Beta", tag + " Alpha");
    assertThat(brands(as("PHARMACY_STAFF").get(list + "gst,asc")))
        .containsExactly(tag + " Beta", tag + " Gamma", tag + " Alpha");
    assertThat(brands(as("PHARMACY_STAFF").get("/api/v1/masters/items?q=" + tag)))
        .containsExactly(tag + " Alpha", tag + " Beta", tag + " Gamma");
    as("PHARMACY_STAFF")
        .get(list + "brand_name,asc")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  private static List<String> brands(ResultActions result) throws Exception {
    return com.jayway.jsonpath.JsonPath.read(
        result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
        "$.rows[*].brandName");
  }

  @Test
  void suppliersNeedAValidUniqueGstin() throws Exception {
    String gstin = "33AAKFS" + String.format("%04d", System.nanoTime() % 10000) + "M1Z2";
    Map<String, Object> s = new HashMap<>();
    s.put("name", "Sri Lakshmi Pharma Distributors");
    s.put("contactPerson", "R. Murugan");
    s.put("phone", "+91 94430 12345");
    s.put("address", "12 Bagalur Road, Hosur");
    s.put("gstNumber", "33AAKFS4821M1Y2");
    s.put("status", "ACTIVE");
    s.put("version", 0);
    as("STORE_INCHARGE")
        .post("/api/v1/masters/suppliers", s)
        .andExpect(status().isUnprocessableContent());
    s.put("gstNumber", gstin.toLowerCase(java.util.Locale.ROOT));
    as("STORE_INCHARGE")
        .post("/api/v1/masters/suppliers", s)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.gstNumber").value(gstin))
        .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.matchesPattern("SUP-\\d{4,}")));
    as("STORE_INCHARGE").post("/api/v1/masters/suppliers", s).andExpect(status().isConflict());
    as("PHARMACY_STAFF").get("/api/v1/masters/suppliers").andExpect(status().isOk());
    as("PHARMACY_STAFF").post("/api/v1/masters/suppliers", s).andExpect(status().isForbidden());
  }

  @Test
  void stockPlacesAreTheTenFixedOnes() throws Exception {
    as("SUPER_ADMIN")
        .get("/api/v1/masters/stock-locations")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(10))
        .andExpect(jsonPath("$[0].code").value("CENTRAL_STORE"));
  }

  private static Map<String, Object> medicine(String brand, String strength, String generic) {
    Map<String, Object> m = new HashMap<>();
    m.put("itemType", "MEDICINE");
    m.put("brandName", brand);
    m.put("genericName", generic);
    m.put("strength", strength);
    m.put("form", "Tablet");
    m.put("manufacturer", "Micro Labs");
    m.put("unit", "Strip");
    m.put("conversion", 1);
    m.put("gstPct", 5);
    m.put("reorderLevel", 20);
    m.put("version", 0);
    return m;
  }

  private int supplierId() throws Exception {
    String gst = String.format("33%05dBILLNAMES", System.nanoTime() % 100000).substring(0, 15);
    jdbc.sql(
            "INSERT INTO suppliers (name, contact_person, phone, address, gst_number, status,"
                + " created_at, created_by) SELECT 'Names Pharma', 'Ravi', '9876543210', 'Hosur',"
                + " :g, 'ACTIVE', NOW(3), MIN(id) FROM users")
        .param("g", gst)
        .update();
    return jdbc.sql("SELECT id FROM suppliers WHERE gst_number = :g")
        .param("g", gst)
        .query(Integer.class)
        .single();
  }

  @Test
  void aSuppliersBillIsMatchedNewMedicinesAreAddedTogetherAndChoicesAreRemembered()
      throws Exception {
    as("SUPER_ADMIN");
    int supplier = supplierId();
    Browser store = as("STORE_INCHARGE");
    String brand = "Zq" + Long.toString(System.nanoTime(), 36).replaceAll("[0-9]", "x");

    Map<String, Object> noReorderLevel = medicine(brand + " 500", "500 mg", "Paracetamol");
    noReorderLevel.remove("reorderLevel");
    noReorderLevel.remove("genericName");
    ResultActions added =
        store
            .post(
                "/api/v1/masters/items/bulk",
                Map.of(
                    "items",
                    List.of(medicine(brand + " 650", "650 mg", "Paracetamol"), noReorderLevel)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.length()").value(2));
    int first = read(added, "$[0].id");
    assertThat(
            jdbc.sql("SELECT reorder_level FROM items WHERE brand_name = :b")
                .param("b", brand + " 500")
                .query(BigDecimal.class)
                .single())
        .isZero();

    store
        .post(
            "/api/v1/masters/items/bulk",
            Map.of(
                "items",
                List.of(
                    medicine(brand + " 250", "250 mg", "Paracetamol"),
                    medicine(brand + " 650", "650 mg", "Paracetamol"))))
        .andExpect(status().isConflict());
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM items WHERE brand_name = :b")
                .param("b", brand + " 250")
                .query(Integer.class)
                .single())
        .isZero();

    Map<String, Object> ask =
        Map.of(
            "supplierId",
            supplier,
            "names",
            List.of(
                Map.of("name", brand.toUpperCase() + "-650 TAB 15'S"),
                Map.of("name", brand + " 1000 Tablet"),
                Map.of("name", "Nothing Like It 5")));
    store
        .post("/api/v1/masters/items/match", ask)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].how").value("NAME"))
        .andExpect(jsonPath("$[0].item.id").value(first))
        .andExpect(jsonPath("$[1].item").isEmpty())
        .andExpect(jsonPath("$[1].suggestions.length()").value(2))
        .andExpect(jsonPath("$[2].suggestions.length()").value(0));

    store
        .put(
            "/api/v1/masters/suppliers/" + supplier + "/item-names",
            Map.of("names", List.of(Map.of("name", "nothing like  it 5", "itemId", first))))
        .andExpect(status().isNoContent());
    store
        .post("/api/v1/masters/items/match", ask)
        .andExpect(jsonPath("$[2].how").value("REMEMBERED"))
        .andExpect(jsonPath("$[2].item.id").value(first));

    as("RECEPTION").post("/api/v1/masters/items/match", ask).andExpect(status().isForbidden());
    as("RECEPTION")
        .post("/api/v1/masters/items/bulk", Map.of("items", List.of(medicine("X", "1", "Y"))))
        .andExpect(status().isForbidden());
    as("RECEPTION")
        .put(
            "/api/v1/masters/suppliers/" + supplier + "/item-names",
            Map.of("names", List.of(Map.of("name", "x", "itemId", first))))
        .andExpect(status().isForbidden());
  }
}
