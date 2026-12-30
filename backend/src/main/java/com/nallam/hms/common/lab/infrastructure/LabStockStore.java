package com.nallam.hms.common.lab.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** What lab stock was used for, open packs and counts (slice L3a). */
@Repository
public class LabStockStore {

  public record NewUse(
      long itemId,
      String kind,
      BigDecimal qty,
      BigDecimal shortQty,
      Long orderItemId,
      Long sampleId,
      Long countId,
      String note,
      LocalDate day,
      LocalDateTime at,
      long by) {}

  public record Use(
      long id,
      long itemId,
      String kind,
      BigDecimal qty,
      BigDecimal shortQty,
      String tube,
      String note,
      LocalDateTime at,
      long by) {}

  public record Short(long useId, BigDecimal qty) {}

  /** A drawn tube: its type and the tests in it. */
  public record Drawn(long sampleId, String container, long orderItemId, long tariffId) {}

  public record OpenPack(
      long itemId, long batchId, LocalDateTime openedAt, LocalDate useBy, long openedBy) {}

  public record Count(
      long id,
      LocalDate day,
      String status,
      LocalDateTime countedAt,
      long countedBy,
      LocalDateTime reviewedAt,
      Long reviewedBy,
      String reviewNote) {}

  public record CountLine(long countId, long itemId, BigDecimal system, BigDecimal counted) {}

  private final JdbcClient jdbc;

  LabStockStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Two people working on the same item come one after the other. */
  public void lockItem(long itemId) {
    jdbc.sql("SELECT item_id FROM lab_items WHERE item_id = :i FOR UPDATE")
        .param("i", itemId)
        .query(Long.class)
        .optional();
  }

  public List<Drawn> drawn(String tubeCode) {
    return jdbc.sql(
            """
            SELECT s.id, s.container, i.id, i.tariff_id FROM lab_samples s
              JOIN lab_sample_orders so ON so.sample_id = s.id
              JOIN order_items i ON i.id = so.order_item_id
            WHERE s.tube_code = :c AND i.status <> 'CANCELLED' ORDER BY i.id
            """)
        .param("c", tubeCode)
        .query((rs, n) -> new Drawn(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getLong(4)))
        .list();
  }

  public long addUse(NewUse u) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO lab_kit_uses (item_id, kind, qty, short_qty, order_item_id, sample_id,
              count_id, note, business_date, used_at, used_by)
            VALUES (:i, :k, :q, :s, :o, :sample, :c, :n, :d, :at, :by)
            """)
        .param("i", u.itemId())
        .param("k", u.kind())
        .param("q", u.qty())
        .param("s", u.shortQty())
        .param("o", u.orderItemId())
        .param("sample", u.sampleId())
        .param("c", u.countId())
        .param("n", u.note())
        .param("d", u.day())
        .param("at", u.at())
        .param("by", u.by())
        .update(key, "id");
    return key.getKeyAs(Number.class).longValue();
  }

  public void setShort(long useId, BigDecimal qty) {
    jdbc.sql("UPDATE lab_kit_uses SET short_qty = :q WHERE id = :id")
        .param("q", qty)
        .param("id", useId)
        .update();
  }

  /** Oldest first; a locking read, so a use saved a moment ago is seen. */
  public List<Short> openShorts(long itemId) {
    return jdbc.sql(
            """
            SELECT id, short_qty FROM lab_kit_uses WHERE item_id = :i AND short_qty > 0
            ORDER BY id FOR UPDATE
            """)
        .param("i", itemId)
        .query((rs, n) -> new Short(rs.getLong(1), rs.getBigDecimal(2)))
        .list();
  }

  public Map<Long, BigDecimal> shorts() {
    Map<Long, BigDecimal> out = new HashMap<>();
    jdbc.sql(
            """
            SELECT item_id, SUM(short_qty) FROM lab_kit_uses WHERE short_qty > 0 GROUP BY item_id
            """)
        .query(
            rs -> {
              out.put(rs.getLong(1), rs.getBigDecimal(2));
            });
    return out;
  }

  /** LR-13: the kits of a rejected tube are kept as a repeat, never given back. */
  public void relabelRepeat(long sampleId) {
    jdbc.sql("UPDATE lab_kit_uses SET kind = 'REPEAT' WHERE sample_id = :s AND kind = 'TEST'")
        .param("s", sampleId)
        .update();
  }

  public List<Use> uses(LocalDate from, LocalDate to, int max) {
    return jdbc.sql(
            """
            SELECT u.id, u.item_id, u.kind, u.qty, u.short_qty, s.tube_code, u.note, u.used_at,
              u.used_by
            FROM lab_kit_uses u LEFT JOIN lab_samples s ON s.id = u.sample_id
            WHERE u.business_date BETWEEN :from AND :to ORDER BY u.id DESC LIMIT :max
            """)
        .param("from", from)
        .param("to", to)
        .param("max", max)
        .query(
            (rs, n) ->
                new Use(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getString(3),
                    rs.getBigDecimal(4),
                    rs.getBigDecimal(5),
                    rs.getString(6),
                    rs.getString(7),
                    rs.getObject(8, LocalDateTime.class),
                    rs.getLong(9)))
        .list();
  }

  /** Units by item and kind in the period. */
  public Map<Long, Map<String, BigDecimal>> totals(LocalDate from, LocalDate to) {
    Map<Long, Map<String, BigDecimal>> out = new HashMap<>();
    jdbc.sql(
            """
            SELECT item_id, kind, SUM(qty) FROM lab_kit_uses
            WHERE business_date BETWEEN :from AND :to GROUP BY item_id, kind
            """)
        .param("from", from)
        .param("to", to)
        .query(
            rs -> {
              out.computeIfAbsent(rs.getLong(1), k -> new HashMap<>())
                  .put(rs.getString(2), rs.getBigDecimal(3));
            });
    return out;
  }

  /** Tests by price-list row billed in the period (not cancelled). */
  public Map<Long, Long> testsBilled(LocalDate from, LocalDate to) {
    return counts(
        """
        SELECT i.tariff_id, COUNT(*) FROM lab_visits v
          JOIN lab_samples s ON s.lab_visit_id = v.id
          JOIN lab_sample_orders so ON so.sample_id = s.id
          JOIN order_items i ON i.id = so.order_item_id
        WHERE v.business_date BETWEEN :from AND :to AND i.status <> 'CANCELLED'
        GROUP BY i.tariff_id
        """,
        from,
        to);
  }

  /** Tests whose sample, as it stands now, was drawn in the period. */
  public Map<Long, Long> testsRun(LocalDate from, LocalDate to) {
    return counts(
        """
        SELECT i.tariff_id, COUNT(*) FROM lab_samples s
          JOIN lab_sample_orders so ON so.sample_id = s.id
          JOIN order_items i ON i.id = so.order_item_id
        WHERE s.collected_at >= :from AND s.collected_at < DATE_ADD(:to, INTERVAL 1 DAY)
          AND i.status <> 'CANCELLED'
        GROUP BY i.tariff_id
        """,
        from,
        to);
  }

  private Map<Long, Long> counts(String sql, LocalDate from, LocalDate to) {
    Map<Long, Long> out = new HashMap<>();
    jdbc.sql(sql)
        .param("from", from)
        .param("to", to)
        .query(
            rs -> {
              out.put(rs.getLong(1), rs.getLong(2));
            });
    return out;
  }

  /** Tubes by type: billed in the period, and drawn in the period. */
  public Map<String, long[]> tubes(LocalDate from, LocalDate to) {
    Map<String, long[]> out = new HashMap<>();
    jdbc.sql(
            """
            SELECT s.container, SUM(v.business_date BETWEEN :from AND :to),
              SUM(COALESCE(s.collected_at >= :from
                AND s.collected_at < DATE_ADD(:to, INTERVAL 1 DAY), 0))
            FROM lab_samples s JOIN lab_visits v ON v.id = s.lab_visit_id
            WHERE v.status = 'OPEN' AND (v.business_date BETWEEN :from AND :to
              OR s.collected_at >= :from AND s.collected_at < DATE_ADD(:to, INTERVAL 1 DAY))
            GROUP BY s.container
            """)
        .param("from", from)
        .param("to", to)
        .query(
            rs -> {
              out.put(rs.getString(1), new long[] {rs.getLong(2), rs.getLong(3)});
            });
    return out;
  }

  public List<OpenPack> openPacks() {
    return jdbc.sql(
            """
            SELECT item_id, batch_id, opened_at, use_by, opened_by FROM lab_open_packs
            WHERE closed_at IS NULL ORDER BY opened_at DESC
            """)
        .query(
            (rs, n) ->
                new OpenPack(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getObject(3, LocalDateTime.class),
                    rs.getObject(4, LocalDate.class),
                    rs.getLong(5)))
        .list();
  }

  /** Opening a pack finishes the one before it. */
  public void open(long itemId, long batchId, LocalDate useBy, LocalDateTime at, long by) {
    jdbc.sql(
            """
            UPDATE lab_open_packs SET closed_at = :at, closed_by = :by
            WHERE item_id = :i AND closed_at IS NULL
            """)
        .param("at", at)
        .param("by", by)
        .param("i", itemId)
        .update();
    jdbc.sql(
            """
            INSERT INTO lab_open_packs (item_id, batch_id, opened_at, opened_by, use_by)
            VALUES (:i, :b, :at, :by, :use)
            """)
        .param("i", itemId)
        .param("b", batchId)
        .param("at", at)
        .param("by", by)
        .param("use", useBy)
        .update();
  }

  public long addCount(LocalDate day, LocalDateTime at, long by) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO lab_counts (business_date, status, counted_at, counted_by)
            VALUES (:d, 'MATCHED', :at, :by)
            """)
        .param("d", day)
        .param("at", at)
        .param("by", by)
        .update(key, "id");
    return key.getKeyAs(Number.class).longValue();
  }

  public void addCountLine(CountLine l) {
    jdbc.sql(
            """
            INSERT INTO lab_count_lines (count_id, item_id, system_qty, counted_qty)
            VALUES (:c, :i, :s, :q)
            """)
        .param("c", l.countId())
        .param("i", l.itemId())
        .param("s", l.system())
        .param("q", l.counted())
        .update();
  }

  public void submit(long countId) {
    jdbc.sql("UPDATE lab_counts SET status = 'SUBMITTED' WHERE id = :id")
        .param("id", countId)
        .update();
  }

  public boolean review(long countId, String note, LocalDateTime at, long by) {
    return jdbc.sql(
                """
                UPDATE lab_counts SET status = 'REVIEWED', review_note = :n, reviewed_at = :at,
                  reviewed_by = :by WHERE id = :id AND status = 'SUBMITTED'
                """)
            .param("n", note)
            .param("at", at)
            .param("by", by)
            .param("id", countId)
            .update()
        == 1;
  }

  public List<Count> counts(int max) {
    return jdbc.sql(
            """
            SELECT id, business_date, status, counted_at, counted_by, reviewed_at, reviewed_by,
              review_note
            FROM lab_counts ORDER BY status = 'SUBMITTED' DESC, id DESC LIMIT :max
            """)
        .param("max", max)
        .query(
            (rs, n) ->
                new Count(
                    rs.getLong(1),
                    rs.getObject(2, LocalDate.class),
                    rs.getString(3),
                    rs.getObject(4, LocalDateTime.class),
                    rs.getLong(5),
                    rs.getObject(6, LocalDateTime.class),
                    rs.getObject(7, Long.class),
                    rs.getString(8)))
        .list();
  }

  public List<CountLine> countLines(List<Long> countIds) {
    if (countIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            SELECT count_id, item_id, system_qty, counted_qty FROM lab_count_lines
            WHERE count_id IN (:ids) ORDER BY count_id, item_id
            """)
        .param("ids", countIds)
        .query(
            (rs, n) ->
                new CountLine(
                    rs.getLong(1), rs.getLong(2), rs.getBigDecimal(3), rs.getBigDecimal(4)))
        .list();
  }

  /** When each item was last counted. */
  public Map<Long, LocalDate> lastCounted() {
    Map<Long, LocalDate> out = new HashMap<>();
    jdbc.sql(
            """
            SELECT l.item_id, MAX(c.business_date) FROM lab_count_lines l
              JOIN lab_counts c ON c.id = l.count_id GROUP BY l.item_id
            """)
        .query(
            rs -> {
              out.put(rs.getLong(1), rs.getObject(2, LocalDate.class));
            });
    return out;
  }

  public Optional<Long> sample(String tubeCode) {
    return jdbc.sql("SELECT id FROM lab_samples WHERE tube_code = :c")
        .param("c", tubeCode)
        .query(Long.class)
        .optional();
  }
}
