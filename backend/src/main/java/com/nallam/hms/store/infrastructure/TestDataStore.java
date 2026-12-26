package com.nallam.hms.store.infrastructure;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL that clears test stock on staging and laptops (D-060). The one place allowed to delete stock
 * rows and to reach over the module walls; it does not exist in production.
 */
@Repository
@ConditionalOnProperty(name = "hms.deployment.environment", havingValue = "STAGING")
public class TestDataStore {

  /** What receiving a bill writes. Anything else pointing at an item means the item was used. */
  private static final Set<String> RECEIVING_TABLES =
      Set.of("batches", "stock_movements", "stock_balances", "grn_lines", "supplier_item_names");

  private static final Map<String, String> REASONS =
      Map.of(
          "pharmacy_sale_lines", "sold in the pharmacy",
          "op_prescription_lines", "on a prescription",
          "order_items", "on an order",
          "stock_transfer_lines", "sent to another place",
          "stock_adjustments", "has a stock correction",
          "stock_request_lines", "on a stock request",
          "stock_request_issues", "given on a stock request",
          "pharmacy_count_lines", "in a pharmacy count");

  private record Link(String table, String column, String target) {}

  private final JdbcClient jdbc;

  TestDataStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Every item, locked, so no sale or receipt can start using one while it is being cleared. */
  public Map<Long, String> lockItems() {
    return items("SELECT id, brand_name FROM items ORDER BY brand_name, id FOR UPDATE");
  }

  public Map<Long, String> items() {
    return items("SELECT id, brand_name FROM items ORDER BY brand_name, id");
  }

  private Map<Long, String> items(String sql) {
    Map<Long, String> out = new LinkedHashMap<>();
    jdbc.sql(sql).query((rs, row) -> out.put(rs.getLong(1), rs.getString(2))).list();
    return out;
  }

  /** Used item → why. Read from the foreign keys, so a new module's table counts by itself. */
  public Map<Long, String> used() {
    Map<Long, String> out = new LinkedHashMap<>();
    for (Link link : links()) {
      String ids =
          "SELECT DISTINCT `"
              + link.column()
              + "` FROM `"
              + link.table()
              + "` WHERE `"
              + link.column()
              + "` IS NOT NULL";
      String sql =
          "items".equals(link.target())
              ? ids
              : "SELECT DISTINCT item_id FROM batches WHERE id IN (" + ids + ")";
      String reason = REASONS.getOrDefault(link.table(), "used in " + link.table());
      jdbc.sql(sql).query(Long.class).list().forEach(id -> out.putIfAbsent(id, reason));
    }
    jdbc.sql("SELECT DISTINCT item_id FROM stock_movements WHERE type <> 'GRN'")
        .query(Long.class)
        .list()
        .forEach(id -> out.putIfAbsent(id, "its stock was moved"));
    return out;
  }

  private List<Link> links() {
    return jdbc
        .sql(
            """
            SELECT table_name, column_name, referenced_table_name
            FROM information_schema.key_column_usage
            WHERE table_schema = DATABASE() AND referenced_table_schema = DATABASE()
              AND referenced_table_name IN ('items', 'batches')
            ORDER BY table_name, column_name
            """)
        .query((rs, row) -> new Link(rs.getString(1), rs.getString(2), rs.getString(3)))
        .list()
        .stream()
        .filter(l -> !RECEIVING_TABLES.contains(l.table()))
        .toList();
  }

  public int countBatches(Collection<Long> items) {
    return count("SELECT COUNT(*) FROM batches WHERE item_id IN (:items)", items);
  }

  public int countReceipts(Collection<Long> items) {
    return count("SELECT COUNT(DISTINCT grn_id) FROM grn_lines WHERE item_id IN (:items)", items);
  }

  private int count(String sql, Collection<Long> items) {
    return items.isEmpty() ? 0 : jdbc.sql(sql).param("items", items).query(Integer.class).single();
  }

  public void deleteStock(Collection<Long> items) {
    List<Long> receipts =
        jdbc.sql("SELECT DISTINCT grn_id FROM grn_lines WHERE item_id IN (:items)")
            .param("items", items)
            .query(Long.class)
            .list();
    for (String table : List.of("stock_balances", "stock_movements", "grn_lines", "batches")) {
      jdbc.sql("DELETE FROM " + table + " WHERE item_id IN (:items)")
          .param("items", items)
          .update();
    }
    if (!receipts.isEmpty()) {
      deleteEmptyReceipts(receipts);
      retotal(receipts);
    }
  }

  private void deleteEmptyReceipts(List<Long> receipts) {
    List<Long> empty =
        jdbc.sql(
                "SELECT g.id FROM grns g WHERE g.id IN (:ids)"
                    + " AND NOT EXISTS (SELECT 1 FROM grn_lines l WHERE l.grn_id = g.id)")
            .param("ids", receipts)
            .query(Long.class)
            .list();
    if (empty.isEmpty()) {
      return;
    }
    List<Long> approvals =
        jdbc.sql("SELECT approval_id FROM grns WHERE id IN (:ids) AND approval_id IS NOT NULL")
            .param("ids", empty)
            .query(Long.class)
            .list();
    jdbc.sql("DELETE FROM grn_files WHERE grn_id IN (:ids)").param("ids", empty).update();
    jdbc.sql("DELETE FROM grns WHERE id IN (:ids)").param("ids", empty).update();
    if (!approvals.isEmpty()) {
      jdbc.sql("DELETE FROM approval_requests WHERE id IN (:ids)").param("ids", approvals).update();
    }
  }

  /**
   * A receipt that keeps some lines must add up again; its printed bill total no longer applies.
   */
  private void retotal(List<Long> receipts) {
    jdbc.sql(
            """
            UPDATE grns g
            JOIN (SELECT grn_id, SUM(amount) sub, SUM(ROUND(amount * gst_pct / 100, 2)) tax
                  FROM grn_lines WHERE grn_id IN (:ids) GROUP BY grn_id) s ON s.grn_id = g.id
            SET g.subtotal = s.sub, g.tax = s.tax, g.total = s.sub + s.tax,
                g.bill_total = NULL, g.bill_diff = NULL
            """)
        .param("ids", receipts)
        .update();
  }

  public void deleteItems(Collection<Long> items) {
    jdbc.sql("DELETE FROM supplier_item_names WHERE item_id IN (:items)")
        .param("items", items)
        .update();
    jdbc.sql("DELETE FROM items WHERE id IN (:items)").param("items", items).update();
  }
}
