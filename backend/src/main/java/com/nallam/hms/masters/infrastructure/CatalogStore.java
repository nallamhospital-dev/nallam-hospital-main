package com.nallam.hms.masters.infrastructure;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for items, suppliers and stock places. */
@Repository
public class CatalogStore {

  public record Item(
      long id,
      String code,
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
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal gstPct,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal reorderLevel,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal minStockLevel,
      String storage,
      String barcode,
      boolean active,
      int version) {}

  public record ItemPage(List<Item> rows, long total, Map<String, Long> activeByType) {}

  public record Supplier(
      long id,
      String code,
      String name,
      String contactPerson,
      String phone,
      String email,
      String address,
      String gstNumber,
      String drugLicenceNo,
      String status,
      String remarks,
      int version) {}

  public record Location(long id, String code, String name, String type, String note) {}

  private static final String ITEM_COLUMNS =
      "id, code, item_type, brand_name, generic_name, composition, strength, form, manufacturer,"
          + " category, unit, pack_size, purchase_unit, conversion, hsn_code, gst_pct,"
          + " reorder_level, min_stock_level, storage, barcode, active, version";

  private static final String SUPPLIER_COLUMNS =
      "id, code, name, contact_person, phone, email, address, gst_number, drug_licence_no,"
          + " status, remarks, version";

  private final JdbcClient jdbc;

  CatalogStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  // ---- items

  public boolean itemKeyTaken(String key, Long exceptId) {
    return jdbc.sql(
                "SELECT COUNT(*) FROM items WHERE name_key = :k"
                    + " AND (:except IS NULL OR id <> :except)")
            .param("k", key)
            .param("except", exceptId)
            .query(Long.class)
            .single()
        > 0;
  }

  /** Inserts the item and gives it its code from the row id (demo: MED-0001). */
  public long insertItem(Item i, String key, LocalDateTime at, long by) {
    GeneratedKeyHolder holder = new GeneratedKeyHolder();
    bindItem(
            jdbc.sql(
                """
                INSERT INTO items (item_type, brand_name, name_key, generic_name, composition,
                  strength, form, manufacturer, category, unit, pack_size, purchase_unit,
                  conversion, hsn_code, gst_pct, reorder_level, min_stock_level, storage, barcode,
                  active, created_at, created_by, updated_at, updated_by)
                VALUES (:type, :brand, :key, :generic, :composition, :strength, :form, :maker,
                  :category, :unit, :pack, :purchase, :conversion, :hsn, :gst, :reorder, :min,
                  :storage, :barcode, TRUE, :at, :by, :at, :by)
                """),
            i,
            key)
        .param("at", at)
        .param("by", by)
        .update(holder, "id");
    long id = java.util.Objects.requireNonNull(holder.getKey()).longValue();
    jdbc.sql("UPDATE items SET code = :code WHERE id = :id")
        .param("code", String.format(Locale.ROOT, "MED-%04d", id))
        .param("id", id)
        .update();
    return id;
  }

  public boolean updateItem(long id, int version, Item i, String key, LocalDateTime at, long by) {
    return bindItem(
                jdbc.sql(
                    """
                    UPDATE items SET item_type = :type, brand_name = :brand, name_key = :key,
                      generic_name = :generic, composition = :composition, strength = :strength,
                      form = :form, manufacturer = :maker, category = :category, unit = :unit,
                      pack_size = :pack, purchase_unit = :purchase, conversion = :conversion,
                      hsn_code = :hsn, gst_pct = :gst, reorder_level = :reorder,
                      min_stock_level = :min, storage = :storage, barcode = :barcode,
                      updated_at = :at, updated_by = :by, version = version + 1
                    WHERE id = :id AND version = :version
                    """),
                i,
                key)
            .param("at", at)
            .param("by", by)
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  public boolean setItemActive(long id, int version, boolean active, LocalDateTime at, long by) {
    return jdbc.sql(
                """
                UPDATE items SET active = :a, updated_at = :at, updated_by = :by,
                  version = version + 1
                WHERE id = :id AND version = :version
                """)
            .param("a", active)
            .param("at", at)
            .param("by", by)
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  public List<Item> itemsByIds(Collection<Long> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    return jdbc.sql("SELECT " + ITEM_COLUMNS + " FROM items WHERE id IN (:ids)")
        .param("ids", ids)
        .query(CatalogStore::item)
        .list();
  }

  /** Every active non-lab item, without a limit: matching must see the whole list. */
  public List<Item> activeStockItems() {
    return jdbc.sql(
            "SELECT "
                + ITEM_COLUMNS
                + " FROM items WHERE active = TRUE AND item_type <> 'LAB' ORDER BY id")
        .query(CatalogStore::item)
        .list();
  }

  public Map<String, Long> supplierItemNames(long supplierId) {
    Map<String, Long> out = new LinkedHashMap<>();
    jdbc.sql("SELECT name_key, item_id FROM supplier_item_names WHERE supplier_id = :s")
        .param("s", supplierId)
        .query((rs, n) -> out.put(rs.getString("name_key"), rs.getLong("item_id")))
        .list();
    return out;
  }

  public void rememberItemNames(
      long supplierId, Map<String, Long> itemByName, LocalDateTime at, long by) {
    itemByName.forEach(
        (name, item) ->
            jdbc.sql(
                    """
                    INSERT INTO supplier_item_names
                      (supplier_id, name_key, item_id, updated_at, updated_by)
                    VALUES (:s, :n, :i, :at, :by)
                    ON DUPLICATE KEY UPDATE item_id = :i, updated_at = :at, updated_by = :by
                    """)
                .param("s", supplierId)
                .param("n", name)
                .param("i", item)
                .param("at", at)
                .param("by", by)
                .update());
  }

  private static final int MAX_WORDS = 8;

  /**
   * Active items, lab items only with {@code labToo}; {@code q} null lists all of them (store
   * screens). Every word typed must be in the code, brand, generic name or strength, so "dolo 650
   * mg" finds brand Dolo, 650 mg.
   */
  public List<Item> searchStockItems(String q, int limit, boolean labToo) {
    StringBuilder where =
        new StringBuilder(" WHERE active = TRUE" + (labToo ? "" : " AND item_type <> 'LAB'"));
    Map<String, Object> words = new HashMap<>();
    if (q != null && !q.isBlank()) {
      for (String word : q.strip().split("\\s+", MAX_WORDS)) {
        String p = "w" + words.size();
        words.put(p, "%" + escape(word) + "%");
        where.append(
            (" AND (code LIKE :w ESCAPE '!' OR brand_name LIKE :w ESCAPE '!'"
                    + " OR generic_name LIKE :w ESCAPE '!' OR strength LIKE :w ESCAPE '!')")
                .replace(":w", ":" + p));
      }
    }
    return jdbc.sql(
            "SELECT " + ITEM_COLUMNS + " FROM items" + where + " ORDER BY brand_name LIMIT :n")
        .params(words)
        .param("n", limit)
        .query(CatalogStore::item)
        .list();
  }

  public Optional<Item> item(long id) {
    return jdbc.sql("SELECT " + ITEM_COLUMNS + " FROM items WHERE id = :id")
        .param("id", id)
        .query(CatalogStore::item)
        .optional();
  }

  /**
   * Search by name, generic, code, maker or composition; % and _ typed in the box match only
   * themselves.
   */
  /**
   * The demo's sortable columns; only these names reach SQL, and the id breaks ties in the same
   * direction. "Active" sorts before "Inactive", as the words do on screen.
   */
  private static final Map<String, String> ITEM_SORT_COLUMNS =
      Map.ofEntries(
          Map.entry("code", "code"),
          Map.entry("item", "brand_name"),
          Map.entry("type", "item_type"),
          Map.entry("generic", "generic_name"),
          Map.entry("strength", "strength"),
          Map.entry("category", "category"),
          Map.entry("unit", "unit"),
          Map.entry("gst", "gst_pct"),
          Map.entry("reorder", "reorder_level"),
          Map.entry("status", "active"));

  static String itemOrderBy(String sort) {
    String[] parts = sort == null ? new String[0] : sort.split(",", 2);
    String column = parts.length == 2 ? ITEM_SORT_COLUMNS.get(parts[0]) : null;
    if (column == null || !("asc".equals(parts[1]) || "desc".equals(parts[1]))) {
      return "brand_name ASC, id ASC";
    }
    boolean ascending = "asc".equals(parts[1]) != "status".equals(parts[0]);
    String dir = ascending ? "ASC" : "DESC";
    return column + " " + dir + ", id " + dir;
  }

  public ItemPage items(
      String q,
      String type,
      String category,
      String form,
      Boolean active,
      int page,
      int size,
      String sort) {
    StringBuilder where = new StringBuilder(" WHERE item_type <> 'LAB'");
    Map<String, Object> params = new LinkedHashMap<>();
    if (q != null && !q.isBlank()) {
      where.append(
          " AND (brand_name LIKE :q ESCAPE '!' OR generic_name LIKE :q ESCAPE '!'"
              + " OR code LIKE :q ESCAPE '!' OR manufacturer LIKE :q ESCAPE '!'"
              + " OR composition LIKE :q ESCAPE '!')");
      params.put("q", "%" + escape(q.strip()) + "%");
    }
    if (type != null && !type.isBlank()) {
      where.append(" AND item_type = :type");
      params.put("type", type);
    }
    if (category != null && !category.isBlank()) {
      where.append(" AND category = :category");
      params.put("category", category);
    }
    if (form != null && !form.isBlank()) {
      where.append(" AND form = :form");
      params.put("form", form);
    }
    if (active != null) {
      where.append(" AND active = :active");
      params.put("active", active);
    }
    long total =
        jdbc.sql("SELECT COUNT(*) FROM items" + where).params(params).query(Long.class).single();
    List<Item> rows =
        jdbc.sql(
                "SELECT "
                    + ITEM_COLUMNS
                    + " FROM items"
                    + where
                    + " ORDER BY "
                    + itemOrderBy(sort)
                    + " LIMIT :size OFFSET :offset")
            .params(params)
            .param("size", size)
            .param("offset", (long) page * size)
            .query(CatalogStore::item)
            .list();
    Map<String, Long> counts = new LinkedHashMap<>();
    jdbc.sql(
            "SELECT item_type, COUNT(*) FROM items WHERE active = TRUE AND item_type <> 'LAB'"
                + " GROUP BY item_type")
        .query(
            rs -> {
              counts.put(rs.getString(1), rs.getLong(2));
            });
    return new ItemPage(rows, total, counts);
  }

  public List<String> itemValues(String column) {
    if (!List.of("category", "form").contains(column)) {
      throw new IllegalArgumentException(column);
    }
    return jdbc.sql(
            "SELECT DISTINCT "
                + column
                + " FROM items WHERE "
                + column
                + " IS NOT NULL AND item_type <> 'LAB' ORDER BY 1")
        .query(String.class)
        .list();
  }

  // ---- suppliers

  public List<Supplier> suppliers() {
    return jdbc.sql("SELECT " + SUPPLIER_COLUMNS + " FROM suppliers ORDER BY name")
        .query(CatalogStore::supplier)
        .list();
  }

  public Optional<Supplier> supplier(long id) {
    return jdbc.sql("SELECT " + SUPPLIER_COLUMNS + " FROM suppliers WHERE id = :id")
        .param("id", id)
        .query(CatalogStore::supplier)
        .optional();
  }

  public boolean gstTaken(String gst, Long exceptId) {
    return jdbc.sql(
                "SELECT COUNT(*) FROM suppliers WHERE gst_number = :g"
                    + " AND (:except IS NULL OR id <> :except)")
            .param("g", gst)
            .param("except", exceptId)
            .query(Long.class)
            .single()
        > 0;
  }

  public long insertSupplier(Supplier s, LocalDateTime at, long by) {
    GeneratedKeyHolder holder = new GeneratedKeyHolder();
    bindSupplier(
            jdbc.sql(
                """
                INSERT INTO suppliers (name, contact_person, phone, email, address, gst_number,
                  drug_licence_no, status, remarks, created_at, created_by, updated_at, updated_by)
                VALUES (:name, :contact, :phone, :email, :address, :gst, :licence, :status,
                  :remarks, :at, :by, :at, :by)
                """),
            s)
        .param("at", at)
        .param("by", by)
        .update(holder, "id");
    long id = java.util.Objects.requireNonNull(holder.getKey()).longValue();
    jdbc.sql("UPDATE suppliers SET code = :code WHERE id = :id")
        .param("code", String.format(Locale.ROOT, "SUP-%04d", id))
        .param("id", id)
        .update();
    return id;
  }

  public boolean updateSupplier(long id, int version, Supplier s, LocalDateTime at, long by) {
    return bindSupplier(
                jdbc.sql(
                    """
                    UPDATE suppliers SET name = :name, contact_person = :contact, phone = :phone,
                      email = :email, address = :address, gst_number = :gst,
                      drug_licence_no = :licence, status = :status, remarks = :remarks,
                      updated_at = :at, updated_by = :by, version = version + 1
                    WHERE id = :id AND version = :version
                    """),
                s)
            .param("at", at)
            .param("by", by)
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  // ---- stock places

  public List<Location> locations() {
    return jdbc.sql(
            "SELECT id, code, name, type, note FROM stock_locations WHERE active = TRUE"
                + " ORDER BY sort_order")
        .query(
            (rs, n) ->
                new Location(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5)))
        .list();
  }

  // ---- helpers

  private static String escape(String text) {
    return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
  }

  private static JdbcClient.StatementSpec bindItem(
      JdbcClient.StatementSpec spec, Item i, String key) {
    return spec.param("type", i.itemType())
        .param("brand", i.brandName())
        .param("key", key)
        .param("generic", i.genericName())
        .param("composition", i.composition())
        .param("strength", i.strength())
        .param("form", i.form())
        .param("maker", i.manufacturer())
        .param("category", i.category())
        .param("unit", i.unit())
        .param("pack", i.packSize())
        .param("purchase", i.purchaseUnit())
        .param("conversion", i.conversion())
        .param("hsn", i.hsnCode())
        .param("gst", i.gstPct())
        .param("reorder", i.reorderLevel())
        .param("min", i.minStockLevel())
        .param("storage", i.storage())
        .param("barcode", i.barcode());
  }

  private static JdbcClient.StatementSpec bindSupplier(JdbcClient.StatementSpec spec, Supplier s) {
    return spec.param("name", s.name())
        .param("contact", s.contactPerson())
        .param("phone", s.phone())
        .param("email", s.email())
        .param("address", s.address())
        .param("gst", s.gstNumber())
        .param("licence", s.drugLicenceNo())
        .param("status", s.status())
        .param("remarks", s.remarks());
  }

  private static Item item(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    return new Item(
        rs.getLong("id"),
        rs.getString("code"),
        rs.getString("item_type"),
        rs.getString("brand_name"),
        rs.getString("generic_name"),
        rs.getString("composition"),
        rs.getString("strength"),
        rs.getString("form"),
        rs.getString("manufacturer"),
        rs.getString("category"),
        rs.getString("unit"),
        rs.getString("pack_size"),
        rs.getString("purchase_unit"),
        rs.getInt("conversion"),
        rs.getString("hsn_code"),
        rs.getBigDecimal("gst_pct"),
        rs.getBigDecimal("reorder_level"),
        rs.getBigDecimal("min_stock_level"),
        rs.getString("storage"),
        rs.getString("barcode"),
        rs.getBoolean("active"),
        rs.getInt("version"));
  }

  private static Supplier supplier(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    return new Supplier(
        rs.getLong("id"),
        rs.getString("code"),
        rs.getString("name"),
        rs.getString("contact_person"),
        rs.getString("phone"),
        rs.getString("email"),
        rs.getString("address"),
        rs.getString("gst_number"),
        rs.getString("drug_licence_no"),
        rs.getString("status"),
        rs.getString("remarks"),
        rs.getInt("version"));
  }
}
