package com.nallam.hms.store.infrastructure;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for stock_transfers (+ lines) and stock_adjustments; the only class that touches them. */
@Repository
public class MovementDocs {

  public record TransferLine(int lineNo, long itemId, long batchId, BigDecimal qty) {}

  public record Transfer(
      long id,
      String transferNo,
      long fromLocation,
      long toLocation,
      String note,
      LocalDateTime createdAt,
      long createdBy) {}

  public record Adjustment(
      long id,
      String adjNo,
      long locationId,
      long itemId,
      long batchId,
      BigDecimal systemQty,
      BigDecimal physicalQty,
      String reason,
      String description,
      boolean highValue,
      String status,
      Long approvalId,
      LocalDateTime requestedAt,
      long requestedBy,
      int version) {}

  private static final String ADJ_COLUMNS =
      "id, adj_no, location_id, item_id, batch_id, system_qty, physical_qty, reason, description,"
          + " high_value, status, approval_id, requested_at, requested_by, version";

  private final JdbcClient jdbc;

  MovementDocs(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long insertTransfer(
      String no,
      long from,
      long to,
      String note,
      LocalDateTime at,
      long by,
      LocalDate day,
      List<TransferLine> lines) {
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO stock_transfers (transfer_no, from_location, to_location, note, created_at,
              created_by, business_date)
            VALUES (:no, :from, :to, :note, :at, :by, :day)
            """)
        .param("no", no)
        .param("from", from)
        .param("to", to)
        .param("note", note)
        .param("at", at)
        .param("by", by)
        .param("day", day)
        .update(key, "id");
    long id = key.getKeyAs(Number.class).longValue();
    for (TransferLine l : lines) {
      jdbc.sql(
              "INSERT INTO stock_transfer_lines (transfer_id, line_no, item_id, batch_id, qty)"
                  + " VALUES (:t, :n, :i, :b, :q)")
          .param("t", id)
          .param("n", l.lineNo())
          .param("i", l.itemId())
          .param("b", l.batchId())
          .param("q", l.qty())
          .update();
    }
    return id;
  }

  public List<Transfer> transfers(LocalDate from, LocalDate to) {
    return jdbc.sql(
            "SELECT id, transfer_no, from_location, to_location, note, created_at, created_by"
                + " FROM stock_transfers WHERE business_date BETWEEN :from AND :to ORDER BY id DESC"
                + " LIMIT 500")
        .param("from", from)
        .param("to", to)
        .query(
            (rs, row) ->
                new Transfer(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getLong(3),
                    rs.getLong(4),
                    rs.getString(5),
                    rs.getObject(6, LocalDateTime.class),
                    rs.getLong(7)))
        .list();
  }

  public List<TransferLine> transferLines(long transferId) {
    return jdbc.sql(
            "SELECT line_no, item_id, batch_id, qty FROM stock_transfer_lines WHERE transfer_id = :t"
                + " ORDER BY line_no")
        .param("t", transferId)
        .query(
            (rs, row) ->
                new TransferLine(rs.getInt(1), rs.getLong(2), rs.getLong(3), rs.getBigDecimal(4)))
        .list();
  }

  public long insertAdjustment(Adjustment a) {
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO stock_adjustments (adj_no, location_id, item_id, batch_id, system_qty,
              physical_qty, reason, description, high_value, status, requested_at, requested_by)
            VALUES (:no, :place, :item, :batch, :sys, :phys, :reason, :desc, :high, 'PENDING',
              :at, :by)
            """)
        .param("no", a.adjNo())
        .param("place", a.locationId())
        .param("item", a.itemId())
        .param("batch", a.batchId())
        .param("sys", a.systemQty())
        .param("phys", a.physicalQty())
        .param("reason", a.reason())
        .param("desc", a.description())
        .param("high", a.highValue())
        .param("at", a.requestedAt())
        .param("by", a.requestedBy())
        .update(key, "id");
    return key.getKeyAs(Number.class).longValue();
  }

  public Optional<Adjustment> lockAdjustment(long id) {
    return jdbc.sql("SELECT " + ADJ_COLUMNS + " FROM stock_adjustments WHERE id = :id FOR UPDATE")
        .param("id", id)
        .query(MovementDocs::adjustment)
        .optional();
  }

  public void setAdjustmentApproval(long id, long approvalId) {
    jdbc.sql("UPDATE stock_adjustments SET approval_id = :a WHERE id = :id")
        .param("a", approvalId)
        .param("id", id)
        .update();
  }

  public boolean decideAdjustment(Adjustment a, String status) {
    return jdbc.sql(
                "UPDATE stock_adjustments SET status = :s, version = version + 1"
                    + " WHERE id = :id AND version = :v AND status = 'PENDING'")
            .param("s", status)
            .param("id", a.id())
            .param("v", a.version())
            .update()
        == 1;
  }

  public List<Adjustment> adjustments(String status) {
    return jdbc.sql(
            "SELECT "
                + ADJ_COLUMNS
                + " FROM stock_adjustments"
                + (status == null ? "" : " WHERE status = :s")
                + " ORDER BY id DESC LIMIT 300")
        .params(status == null ? java.util.Map.of() : java.util.Map.of("s", status))
        .query(MovementDocs::adjustment)
        .list();
  }

  private static Adjustment adjustment(ResultSet rs, int row) throws SQLException {
    return new Adjustment(
        rs.getLong("id"),
        rs.getString("adj_no"),
        rs.getLong("location_id"),
        rs.getLong("item_id"),
        rs.getLong("batch_id"),
        rs.getBigDecimal("system_qty"),
        rs.getBigDecimal("physical_qty"),
        rs.getString("reason"),
        rs.getString("description"),
        rs.getBoolean("high_value"),
        rs.getString("status"),
        (Long) rs.getObject("approval_id", Long.class),
        rs.getObject("requested_at", LocalDateTime.class),
        rs.getLong("requested_by"),
        rs.getInt("version"));
  }
}
