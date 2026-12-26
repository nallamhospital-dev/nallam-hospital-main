package com.nallam.hms.masters.application;

import com.nallam.hms.masters.domain.MasterError;
import com.nallam.hms.masters.domain.MasterRules;
import com.nallam.hms.masters.infrastructure.CatalogStore;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Item List and Suppliers (Store, K09 §2 and K15 §9), and the fixed stock places (K01 §5). */
@Service
public class CatalogService {

  public static final int PAGE_SIZE = 25;

  public record ItemInput(
      String itemType,
      String brandName,
      String genericName,
      String composition,
      String strength,
      String form,
      String manufacturer,
      String category,
      String unit,
      String packSize,
      String purchaseUnit,
      int conversion,
      String hsnCode,
      BigDecimal gstPct,
      BigDecimal reorderLevel,
      BigDecimal minStockLevel,
      String storage,
      String barcode) {}

  public record SupplierInput(
      String name,
      String contactPerson,
      String phone,
      String email,
      String address,
      String gstNumber,
      String drugLicenceNo,
      String status,
      String remarks) {}

  public record ItemPage(
      List<CatalogStore.Item> rows,
      long total,
      int page,
      int size,
      Map<String, Long> activeByType,
      List<String> categories,
      List<String> forms) {}

  private static final Logger log = LoggerFactory.getLogger(CatalogService.class);

  private final CatalogStore store;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  CatalogService(CatalogStore store, AuditTrail audit, CurrentUser currentUser, Clock clock) {
    this.store = store;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  // ---- items

  @Transactional(readOnly = true)
  public ItemPage items(
      String q, String type, String category, String form, Boolean active, int page, String sort) {
    int safe = Math.max(0, page);
    CatalogStore.ItemPage found =
        store.items(q, type, category, form, active, safe, PAGE_SIZE, sort);
    return new ItemPage(
        found.rows(),
        found.total(),
        safe,
        PAGE_SIZE,
        found.activeByType(),
        store.itemValues("category"),
        store.itemValues("form"));
  }

  @Transactional(readOnly = true)
  public CatalogStore.Item item(long id) {
    return store
        .item(id)
        .filter(i -> !"LAB".equals(i.itemType()))
        .orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
  }

  @Transactional
  public CatalogStore.Item addItem(ItemInput in) {
    CatalogStore.Item clean = checkItem(in, 0, 0, true);
    String key = MasterRules.itemKey(clean.brandName(), clean.strength());
    if (store.itemKeyTaken(key, null)) {
      throw new ConflictException(MasterError.NAME_TAKEN, describe(clean));
    }
    long id = store.insertItem(clean, key, now(), currentUser.id());
    audit.record("ITEM_SAVED", "ITEM", Long.toString(id), Map.of("itemType", clean.itemType()));
    log.info("Item added itemId={}", id);
    return item(id);
  }

  /** New medicines found on one supplier bill: all are added, or none. */
  @Transactional
  public List<CatalogStore.Item> addItems(List<ItemInput> items) {
    return items.stream().map(this::addItem).toList();
  }

  @Transactional
  public CatalogStore.Item updateItem(long id, int version, ItemInput in) {
    CatalogStore.Item before = item(id);
    CatalogStore.Item clean = checkItem(in, id, version, before.active());
    String key = MasterRules.itemKey(clean.brandName(), clean.strength());
    if (store.itemKeyTaken(key, id)) {
      throw new ConflictException(MasterError.NAME_TAKEN, describe(clean));
    }
    if (!store.updateItem(id, version, clean, key, now(), currentUser.id())) {
      throw new ConflictException(MasterError.CHANGED);
    }
    List<String> fields = changed(before, clean);
    audit.record("ITEM_SAVED", "ITEM", Long.toString(id), Map.of("fields", fields));
    log.info("Item updated itemId={} fields={}", id, fields);
    return item(id);
  }

  /** Switching off keeps the item and its history; it only leaves new receipts (K09). */
  @Transactional
  public CatalogStore.Item setItemActive(long id, int version, boolean active) {
    item(id);
    if (!store.setItemActive(id, version, active, now(), currentUser.id())) {
      throw new ConflictException(MasterError.CHANGED);
    }
    audit.record("ITEM_SAVED", "ITEM", Long.toString(id), Map.of("active", active));
    log.info("Item switched {} itemId={}", active ? "on" : "off", id);
    return item(id);
  }

  // ---- suppliers

  @Transactional(readOnly = true)
  public List<CatalogStore.Supplier> suppliers() {
    return store.suppliers();
  }

  @Transactional
  public CatalogStore.Supplier addSupplier(SupplierInput in) {
    CatalogStore.Supplier clean = checkSupplier(in, 0, 0);
    if (store.gstTaken(clean.gstNumber(), null)) {
      throw new ConflictException(MasterError.NAME_TAKEN, "A supplier with this GSTIN");
    }
    long id = store.insertSupplier(clean, now(), currentUser.id());
    audit.record("SUPPLIER_SAVED", "SUPPLIER", Long.toString(id), Map.of("status", clean.status()));
    log.info("Supplier added supplierId={}", id);
    return store.supplier(id).orElseThrow();
  }

  @Transactional
  public CatalogStore.Supplier updateSupplier(long id, int version, SupplierInput in) {
    CatalogStore.Supplier before =
        store.supplier(id).orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
    CatalogStore.Supplier clean = checkSupplier(in, id, version);
    if (store.gstTaken(clean.gstNumber(), id)) {
      throw new ConflictException(MasterError.NAME_TAKEN, "A supplier with this GSTIN");
    }
    if (!store.updateSupplier(id, version, clean, now(), currentUser.id())) {
      throw new ConflictException(MasterError.CHANGED);
    }
    List<String> fields = supplierChanges(before, clean);
    audit.record("SUPPLIER_SAVED", "SUPPLIER", Long.toString(id), Map.of("fields", fields));
    log.info("Supplier updated supplierId={} fields={}", id, fields);
    return store.supplier(id).orElseThrow();
  }

  // ---- stock places

  @Transactional(readOnly = true)
  public List<CatalogStore.Location> locations() {
    return store.locations();
  }

  // ---- rules

  private CatalogStore.Item checkItem(ItemInput in, long id, int version, boolean active) {
    String type = in.itemType();
    if ("LAB".equals(type)) {
      throw new BusinessRuleException(MasterError.LAB_ITEMS_ELSEWHERE);
    }
    boolean general = "GENERAL".equals(type);
    String generic = MasterRules.text(in.genericName());
    String strength = MasterRules.text(in.strength());
    String maker = MasterRules.text(in.manufacturer());
    if (!general && generic == null) {
      throw new BusinessRuleException(MasterError.GENERIC_REQUIRED);
    }
    if ("MEDICINE".equals(type) && strength == null) {
      throw new BusinessRuleException(MasterError.STRENGTH_REQUIRED);
    }
    if (!general && maker == null) {
      throw new BusinessRuleException(MasterError.MAKER_REQUIRED);
    }
    if (!MasterRules.gst(in.gstPct())) {
      throw new BusinessRuleException(MasterError.BAD_GST);
    }
    return new CatalogStore.Item(
        id,
        null,
        type,
        MasterRules.text(in.brandName()),
        generic,
        MasterRules.text(in.composition()),
        general ? null : strength,
        general ? null : MasterRules.text(in.form()),
        maker,
        MasterRules.text(in.category()),
        MasterRules.text(in.unit()),
        MasterRules.text(in.packSize()),
        MasterRules.text(in.purchaseUnit()),
        in.conversion(),
        MasterRules.text(in.hsnCode()),
        in.gstPct().setScale(2),
        in.reorderLevel() == null ? BigDecimal.ZERO : in.reorderLevel(),
        in.minStockLevel() == null ? BigDecimal.ZERO : in.minStockLevel(),
        general ? null : MasterRules.text(in.storage()),
        general ? null : MasterRules.text(in.barcode()),
        active,
        version);
  }

  private CatalogStore.Supplier checkSupplier(SupplierInput in, long id, int version) {
    String gst = MasterRules.code(in.gstNumber());
    if (!MasterRules.GSTIN.matcher(gst).matches()) {
      throw new BusinessRuleException(MasterError.BAD_GSTIN);
    }
    return new CatalogStore.Supplier(
        id,
        null,
        MasterRules.text(in.name()),
        MasterRules.text(in.contactPerson()),
        MasterRules.text(in.phone()),
        MasterRules.text(in.email()),
        MasterRules.text(in.address()),
        gst,
        MasterRules.text(in.drugLicenceNo()),
        in.status(),
        MasterRules.text(in.remarks()),
        version);
  }

  private static String describe(CatalogStore.Item i) {
    return i.strength() == null ? i.brandName() : i.brandName() + " " + i.strength();
  }

  private static List<String> changed(CatalogStore.Item a, CatalogStore.Item b) {
    java.util.ArrayList<String> f = new java.util.ArrayList<>();
    diff(f, "itemType", a.itemType(), b.itemType());
    diff(f, "brandName", a.brandName(), b.brandName());
    diff(f, "genericName", a.genericName(), b.genericName());
    diff(f, "composition", a.composition(), b.composition());
    diff(f, "strength", a.strength(), b.strength());
    diff(f, "form", a.form(), b.form());
    diff(f, "manufacturer", a.manufacturer(), b.manufacturer());
    diff(f, "category", a.category(), b.category());
    diff(f, "unit", a.unit(), b.unit());
    diff(f, "packSize", a.packSize(), b.packSize());
    diff(f, "purchaseUnit", a.purchaseUnit(), b.purchaseUnit());
    diff(f, "conversion", a.conversion(), b.conversion());
    diff(f, "hsnCode", a.hsnCode(), b.hsnCode());
    diffNumber(f, "gstPct", a.gstPct(), b.gstPct());
    diffNumber(f, "reorderLevel", a.reorderLevel(), b.reorderLevel());
    diffNumber(f, "minStockLevel", a.minStockLevel(), b.minStockLevel());
    diff(f, "storage", a.storage(), b.storage());
    diff(f, "barcode", a.barcode(), b.barcode());
    return f;
  }

  private static List<String> supplierChanges(CatalogStore.Supplier a, CatalogStore.Supplier b) {
    java.util.ArrayList<String> f = new java.util.ArrayList<>();
    diff(f, "name", a.name(), b.name());
    diff(f, "contactPerson", a.contactPerson(), b.contactPerson());
    diff(f, "phone", a.phone(), b.phone());
    diff(f, "email", a.email(), b.email());
    diff(f, "address", a.address(), b.address());
    diff(f, "gstNumber", a.gstNumber(), b.gstNumber());
    diff(f, "drugLicenceNo", a.drugLicenceNo(), b.drugLicenceNo());
    diff(f, "status", a.status(), b.status());
    diff(f, "remarks", a.remarks(), b.remarks());
    return f;
  }

  private static void diff(List<String> f, String name, Object a, Object b) {
    if (!Objects.equals(a, b)) {
      f.add(name);
    }
  }

  private static void diffNumber(List<String> f, String name, BigDecimal a, BigDecimal b) {
    if (a == null ? b != null : b == null || a.compareTo(b) != 0) {
      f.add(name);
    }
  }

  private LocalDateTime now() {
    return LocalDateTime.now(clock);
  }
}
