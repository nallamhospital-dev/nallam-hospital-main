package com.nallam.hms.masters.infrastructure;

import com.nallam.hms.masters.api.LabItemCatalog.Kit;
import com.nallam.hms.masters.api.LabItemCatalog.LabItem;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The lab side of an item of type LAB; the item row itself stays with {@link CatalogStore}. */
@Repository
public class LabItemStore {

  private final JdbcClient jdbc;

  LabItemStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<LabItem> all() {
    return jdbc.sql(
            """
            SELECT i.id, i.code, i.brand_name, l.kind, i.unit, l.pack_label, l.pack_size, l.storage,
              l.open_days, l.ask_level, l.keep_level, i.min_stock_level, i.gst_pct, l.container,
              i.active, i.version
            FROM lab_items l JOIN items i ON i.id = l.item_id ORDER BY i.brand_name
            """)
        .query(
            (rs, n) ->
                new LabItem(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getString(6),
                    rs.getInt(7),
                    rs.getString(8),
                    rs.getObject(9, Integer.class),
                    rs.getInt(10),
                    rs.getInt(11),
                    rs.getBigDecimal(12).intValue(),
                    rs.getBigDecimal(13),
                    rs.getString(14),
                    rs.getBoolean(15),
                    rs.getInt(16)))
        .list();
  }

  public void save(LabItem i) {
    jdbc.sql(
            """
            INSERT INTO lab_items (item_id, kind, pack_label, pack_size, storage, open_days,
              ask_level, keep_level, container)
            VALUES (:id, :kind, :label, :size, :storage, :open, :ask, :keep, :container)
            ON DUPLICATE KEY UPDATE kind = :kind, pack_label = :label, pack_size = :size,
              storage = :storage, open_days = :open, ask_level = :ask, keep_level = :keep,
              container = :container
            """)
        .param("id", i.id())
        .param("kind", i.kind())
        .param("label", i.packLabel())
        .param("size", i.packSize())
        .param("storage", i.storage())
        .param("open", i.openDays())
        .param("ask", i.askLevel())
        .param("keep", i.keepLevel())
        .param("container", i.container())
        .update();
  }

  public List<Kit> kits() {
    return jdbc.sql("SELECT tariff_id, item_id, qty FROM lab_test_kits ORDER BY tariff_id, item_id")
        .query((rs, n) -> new Kit(rs.getLong(1), rs.getLong(2), rs.getBigDecimal(3)))
        .list();
  }

  public boolean isTest(long tariffId) {
    return jdbc.sql("SELECT COUNT(*) FROM lab_tests WHERE tariff_id = :t")
            .param("t", tariffId)
            .query(Long.class)
            .single()
        == 1;
  }

  public void replaceKits(long tariffId, List<Kit> kits) {
    jdbc.sql("DELETE FROM lab_test_kits WHERE tariff_id = :t").param("t", tariffId).update();
    for (Kit k : kits) {
      jdbc.sql("INSERT INTO lab_test_kits (tariff_id, item_id, qty) VALUES (:t, :i, :q)")
          .param("t", tariffId)
          .param("i", k.itemId())
          .param("q", k.qty())
          .update();
    }
  }
}
