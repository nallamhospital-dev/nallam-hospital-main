package com.nallam.hms.common.stock.infrastructure;

import com.nallam.hms.common.stock.api.MovementType;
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
  public Optional<Long> findBatch(long itemId, String batchNo) {
    return jdbc.sql("SELECT id FROM batches WHERE item_id = :i AND batch_no = :n FOR UPDATE")
        .param("i", itemId)
        .param("n", batchNo)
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

  public List<BatchStock> batchesAt(long itemId, long locationId) {
    return jdbc.sql(
            """
            SELECT b.id, b.batch_no, b.expiry_date, s.qty FROM stock_balances s
            JOIN batches b ON b.id = s.batch_id
            WHERE s.item_id = :i AND s.location_id = :l AND s.qty > 0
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
