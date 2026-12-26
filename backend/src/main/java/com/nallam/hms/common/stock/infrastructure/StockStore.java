package com.nallam.hms.common.stock.infrastructure;

import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.common.stock.api.StockLedger;
import com.nallam.hms.common.stock.api.StockLedger.BatchStock;
import com.nallam.hms.common.stock.api.StockLedger.Move;
import com.nallam.hms.common.stock.api.StockLedger.Movement;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for batches, stock_movements and stock_balances; the only class that touches them. */
@Repository
public class StockStore {

  private final JdbcClient jdbc;

  StockStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<Long> batchItem(long batchId) {
    return jdbc.sql("SELECT item_id FROM batches WHERE id = :b")
        .param("b", batchId)
        .query(Long.class)
        .optional();
  }

  /**
   * A locking read sees rows committed after this transaction began, so a batch another counter
   * added a moment ago is found rather than missed.
   */
  public Optional<Long> findBatch(long itemId, String batchNo, LocalDate expiry) {
    return jdbc.sql(
            "SELECT id FROM batches WHERE item_id = :i AND batch_no = :n AND expiry_date <=> :e"
                + " FOR UPDATE")
        .param("i", itemId)
        .param("n", batchNo)
        .param("e", expiry)
        .query(Long.class)
        .optional();
  }

  /** Empty when a parallel save added the same batch first. */
  public Optional<Long> insertBatch(
      long itemId,
      String batchNo,
      LocalDate expiry,
      BigDecimal mrp,
      BigDecimal rate,
      LocalDateTime at,
      long by) {
    KeyHolder key = new GeneratedKeyHolder();
    try {
      jdbc.sql(
              """
              INSERT INTO batches (item_id, batch_no, expiry_date, mrp, purchase_rate, created_at,
                created_by)
              VALUES (:i, :n, :e, :m, :r, :at, :by)
              """)
          .param("i", itemId)
          .param("n", batchNo)
          .param("e", expiry)
          .param("m", mrp)
          .param("r", rate)
          .param("at", at)
          .param("by", by)
          .update(key, "id");
    } catch (DuplicateKeyException e) {
      return Optional.empty();
    }
    return Optional.of(key.getKeyAs(Number.class).longValue());
  }

  /**
   * The balance row, locked for the rest of the transaction. The zero row is made first (a no-op
   * when it exists), so the first movement of a batch at a place locks too.
   */
  public BigDecimal lockBalance(long batchId, long locationId, long itemId) {
    jdbc.sql(
            "INSERT INTO stock_balances (batch_id, location_id, item_id, qty) VALUES (:b, :l, :i, 0)"
                + " ON DUPLICATE KEY UPDATE batch_id = batch_id")
        .param("b", batchId)
        .param("l", locationId)
        .param("i", itemId)
        .update();
    return jdbc.sql(
            "SELECT qty FROM stock_balances WHERE batch_id = :b AND location_id = :l FOR UPDATE")
        .param("b", batchId)
        .param("l", locationId)
        .query(BigDecimal.class)
        .single();
  }

  public long record(Move m, BigDecimal balanceAfter, LocalDateTime at, LocalDate day, long by) {
    jdbc.sql("UPDATE stock_balances SET qty = :q WHERE batch_id = :b AND location_id = :l")
        .param("q", balanceAfter)
        .param("b", m.batchId())
        .param("l", m.locationId())
        .update();
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO stock_movements (at, business_date, item_id, batch_id, location_id, type,
              qty_in, qty_out, balance_after, ref_type, ref_id, user_id, reason)
            VALUES (:at, :day, :item, :batch, :place, :type, :in, :out, :after, :refType, :refId,
              :by, :reason)
            """)
        .param("at", at)
        .param("day", day)
        .param("item", m.itemId())
        .param("batch", m.batchId())
        .param("place", m.locationId())
        .param("type", m.type().name())
        .param("in", m.qtyIn() == null ? BigDecimal.ZERO : m.qtyIn())
        .param("out", m.qtyOut() == null ? BigDecimal.ZERO : m.qtyOut())
        .param("after", balanceAfter)
        .param("refType", m.refType())
        .param("refId", m.refId())
        .param("by", by)
        .param("reason", m.reason())
        .update(key, "id");
    return key.getKeyAs(Number.class).longValue();
  }

  public Movement movement(long id) {
    return jdbc.sql("SELECT * FROM stock_movements WHERE id = :id")
        .param("id", id)
        .query(
            (rs, row) ->
                new Movement(
                    rs.getLong("id"),
                    rs.getObject("at", LocalDateTime.class),
                    rs.getLong("item_id"),
                    rs.getLong("batch_id"),
                    rs.getLong("location_id"),
                    MovementType.valueOf(rs.getString("type")),
                    rs.getBigDecimal("qty_in"),
                    rs.getBigDecimal("qty_out"),
                    rs.getBigDecimal("balance_after"),
                    rs.getString("ref_type"),
                    (Long) rs.getObject("ref_id", Long.class)))
        .single();
  }

  public BigDecimal available(long itemId, long locationId) {
    return jdbc.sql(
            "SELECT COALESCE(SUM(qty), 0) FROM stock_balances WHERE item_id = :i AND location_id = :l")
        .param("i", itemId)
        .param("l", locationId)
        .query(BigDecimal.class)
        .single();
  }

  public List<StockLedger.Balance> balancesAt(long locationId) {
    return jdbc.sql(
            """
            SELECT s.item_id, b.id, b.batch_no, b.expiry_date, b.mrp, b.purchase_rate, s.qty,
              b.quarantined
            FROM stock_balances s JOIN batches b ON b.id = s.batch_id
            WHERE s.location_id = :l AND s.qty > 0
            ORDER BY s.item_id, b.expiry_date, b.id
            """)
        .param("l", locationId)
        .query(
            (rs, row) ->
                new StockLedger.Balance(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getString(3),
                    rs.getObject(4, LocalDate.class),
                    rs.getBigDecimal(5),
                    rs.getBigDecimal(6),
                    rs.getBigDecimal(7),
                    rs.getBoolean(8)))
        .list();
  }

  public java.util.Map<Long, BigDecimal> outflow(long locationId, LocalDate from, LocalDate to) {
    java.util.Map<Long, BigDecimal> out = new java.util.HashMap<>();
    jdbc.sql(
            "SELECT item_id, SUM(qty_out) FROM stock_movements WHERE location_id = :l"
                + " AND business_date BETWEEN :from AND :to AND qty_out > 0 GROUP BY item_id")
        .param("l", locationId)
        .param("from", from)
        .param("to", to)
        .query((rs, row) -> out.put(rs.getLong(1), rs.getBigDecimal(2)))
        .list();
    return out;
  }

  public void setQuarantine(long batchId, boolean quarantined) {
    jdbc.sql("UPDATE batches SET quarantined = :q WHERE id = :b")
        .param("q", quarantined)
        .param("b", batchId)
        .update();
  }

  public boolean quarantined(long batchId) {
    return jdbc.sql("SELECT quarantined FROM batches WHERE id = :b")
        .param("b", batchId)
        .query(Boolean.class)
        .optional()
        .orElse(false);
  }

  public java.util.Map<Long, String> batchNumbers(java.util.Collection<Long> ids) {
    java.util.Map<Long, String> out = new java.util.HashMap<>();
    if (ids.isEmpty()) {
      return out;
    }
    jdbc.sql("SELECT id, batch_no FROM batches WHERE id IN (:ids)")
        .param("ids", ids)
        .query((rs, row) -> out.put(rs.getLong(1), rs.getString(2)))
        .list();
    return out;
  }

  public BigDecimal balance(long batchId, long locationId) {
    return jdbc.sql("SELECT qty FROM stock_balances WHERE batch_id = :b AND location_id = :l")
        .param("b", batchId)
        .param("l", locationId)
        .query(BigDecimal.class)
        .optional()
        .orElse(BigDecimal.ZERO);
  }

  public List<StockLedger.HistoryLine> history(StockLedger.HistoryFilter f, int page, int size) {
    return where(
            jdbc.sql(
                "SELECT m.id, m.at, m.item_id, m.batch_id, b.batch_no, m.location_id, m.type,"
                    + " m.qty_in, m.qty_out, m.balance_after, m.ref_type, m.ref_id, m.user_id, m.reason"
                    + " FROM stock_movements m JOIN batches b ON b.id = m.batch_id"
                    + clause(f)
                    + " ORDER BY m.id DESC LIMIT :n OFFSET :o"),
            f)
        .param("n", size)
        .param("o", (long) page * size)
        .query(
            (rs, row) ->
                new StockLedger.HistoryLine(
                    rs.getLong(1),
                    rs.getObject(2, LocalDateTime.class),
                    rs.getLong(3),
                    rs.getLong(4),
                    rs.getString(5),
                    rs.getLong(6),
                    MovementType.valueOf(rs.getString(7)),
                    rs.getBigDecimal(8),
                    rs.getBigDecimal(9),
                    rs.getBigDecimal(10),
                    rs.getString(11),
                    (Long) rs.getObject(12, Long.class),
                    rs.getLong(13),
                    rs.getString(14)))
        .list();
  }

  public long historyCount(StockLedger.HistoryFilter f) {
    return where(jdbc.sql("SELECT COUNT(*) FROM stock_movements m" + clause(f)), f)
        .query(Long.class)
        .single();
  }

  private static String clause(StockLedger.HistoryFilter f) {
    StringBuilder w = new StringBuilder(" WHERE m.business_date BETWEEN :from AND :to");
    if (f.locationId() != null) {
      w.append(" AND m.location_id = :place");
    }
    if (f.itemId() != null) {
      w.append(" AND m.item_id = :item");
    }
    if (f.type() != null) {
      w.append(" AND m.type = :type");
    }
    return w.toString();
  }

  private static JdbcClient.StatementSpec where(
      JdbcClient.StatementSpec spec, StockLedger.HistoryFilter f) {
    spec = spec.param("from", f.from()).param("to", f.to());
    if (f.locationId() != null) {
      spec = spec.param("place", f.locationId());
    }
    if (f.itemId() != null) {
      spec = spec.param("item", f.itemId());
    }
    if (f.type() != null) {
      spec = spec.param("type", f.type().name());
    }
    return spec;
  }

  public List<BatchStock> batchesAt(long itemId, long locationId) {
    return jdbc.sql(
            """
            SELECT b.id, b.batch_no, b.expiry_date, s.qty FROM stock_balances s
            JOIN batches b ON b.id = s.batch_id
            WHERE s.item_id = :i AND s.location_id = :l AND s.qty > 0 AND b.quarantined = FALSE
            """)
        .param("i", itemId)
        .param("l", locationId)
        .query(
            (rs, row) ->
                new BatchStock(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getObject(3, LocalDate.class),
                    rs.getBigDecimal(4)))
        .list();
  }
}
