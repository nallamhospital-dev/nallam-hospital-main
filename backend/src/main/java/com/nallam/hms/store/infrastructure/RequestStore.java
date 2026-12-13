package com.nallam.hms.store.infrastructure;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for stock_requests, their lines and what was issued; the only class that touches them. */
@Repository
public class RequestStore {

  public record Header(
      long id,
      String requestNo,
      long locationId,
      String status,
      String note,
      String answer,
      String receiverName,
      LocalDateTime requestedAt,
      long requestedBy,
      LocalDateTime issuedAt,
      Long issuedBy,
      LocalDateTime receivedAt,
      int version) {}

  public record Line(int lineNo, long itemId, BigDecimal askedQty) {}

  public record Issue(
      long id, long itemId, long batchId, BigDecimal issuedQty, BigDecimal receivedQty) {}

  private static final String COLUMNS =
      "id, request_no, location_id, status, note, answer, receiver_name, requested_at, requested_by,"
          + " issued_at, issued_by, received_at, version";

  private final JdbcClient jdbc;

  RequestStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long insert(
      String no,
      long place,
      String note,
      LocalDateTime at,
      long by,
      LocalDate day,
      List<Line> lines) {
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO stock_requests (request_no, location_id, status, note, requested_at,
              requested_by, business_date)
            VALUES (:no, :place, 'REQUESTED', :note, :at, :by, :day)
            """)
        .param("no", no)
        .param("place", place)
        .param("note", note)
        .param("at", at)
        .param("by", by)
        .param("day", day)
        .update(key, "id");
    long id = key.getKeyAs(Number.class).longValue();
    for (Line l : lines) {
      jdbc.sql(
              "INSERT INTO stock_request_lines (request_id, line_no, item_id, asked_qty) VALUES (:r, :n, :i, :q)")
          .param("r", id)
          .param("n", l.lineNo())
          .param("i", l.itemId())
          .param("q", l.askedQty())
          .update();
    }
    return id;
  }

  public Optional<Header> lock(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM stock_requests WHERE id = :id FOR UPDATE")
        .param("id", id)
        .query(RequestStore::header)
        .optional();
  }

  public Optional<Header> find(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM stock_requests WHERE id = :id")
        .param("id", id)
        .query(RequestStore::header)
        .optional();
  }

  public List<Line> lines(long requestId) {
    return jdbc.sql(
            "SELECT line_no, item_id, asked_qty FROM stock_request_lines WHERE request_id = :r ORDER BY line_no")
        .param("r", requestId)
        .query((rs, row) -> new Line(rs.getInt(1), rs.getLong(2), rs.getBigDecimal(3)))
        .list();
  }

  public List<Issue> issues(long requestId) {
    return jdbc.sql(
            "SELECT id, item_id, batch_id, issued_qty, received_qty FROM stock_request_issues"
                + " WHERE request_id = :r ORDER BY id")
        .param("r", requestId)
        .query(
            (rs, row) ->
                new Issue(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getLong(3),
                    rs.getBigDecimal(4),
                    rs.getBigDecimal(5)))
        .list();
  }

  public void addIssue(
      long requestId, long itemId, long batchId, BigDecimal qty, BigDecimal received) {
    jdbc.sql(
            "INSERT INTO stock_request_issues (request_id, item_id, batch_id, issued_qty, received_qty)"
                + " VALUES (:r, :i, :b, :q, :rq)")
        .param("r", requestId)
        .param("i", itemId)
        .param("b", batchId)
        .param("q", qty)
        .param("rq", received)
        .update();
  }

  public void setReceived(long issueId, BigDecimal qty) {
    jdbc.sql("UPDATE stock_request_issues SET received_qty = :q WHERE id = :id")
        .param("q", qty)
        .param("id", issueId)
        .update();
  }

  /** Every status change, guarded by the status and version the caller read. */
  public boolean move(
      Header was,
      String to,
      String answer,
      String receiver,
      LocalDateTime issuedAt,
      Long issuedBy,
      LocalDateTime receivedAt,
      Long receivedBy) {
    return jdbc.sql(
                """
                UPDATE stock_requests SET status = :to,
                  answer = COALESCE(:answer, answer), receiver_name = COALESCE(:receiver, receiver_name),
                  issued_at = COALESCE(:issuedAt, issued_at), issued_by = COALESCE(:issuedBy, issued_by),
                  received_at = COALESCE(:receivedAt, received_at),
                  received_by = COALESCE(:receivedBy, received_by), version = version + 1
                WHERE id = :id AND version = :v AND status = :from
                """)
            .param("to", to)
            .param("answer", answer)
            .param("receiver", receiver)
            .param("issuedAt", issuedAt)
            .param("issuedBy", issuedBy)
            .param("receivedAt", receivedAt)
            .param("receivedBy", receivedBy)
            .param("id", was.id())
            .param("v", was.version())
            .param("from", was.status())
            .update()
        == 1;
  }

  /** Requests for these places (null = all places), newest first. */
  public List<Header> list(Collection<Long> places, Collection<String> statuses) {
    StringBuilder sql = new StringBuilder("SELECT " + COLUMNS + " FROM stock_requests WHERE 1 = 1");
    if (places != null) {
      if (places.isEmpty()) {
        return List.of();
      }
      sql.append(" AND location_id IN (:places)");
    }
    if (statuses != null) {
      sql.append(" AND status IN (:statuses)");
    }
    sql.append(" ORDER BY id DESC LIMIT 300");
    var spec = jdbc.sql(sql.toString());
    if (places != null) {
      spec = spec.param("places", places);
    }
    if (statuses != null) {
      spec = spec.param("statuses", statuses);
    }
    return spec.query(RequestStore::header).list();
  }

  private static Header header(ResultSet rs, int row) throws SQLException {
    return new Header(
        rs.getLong("id"),
        rs.getString("request_no"),
        rs.getLong("location_id"),
        rs.getString("status"),
        rs.getString("note"),
        rs.getString("answer"),
        rs.getString("receiver_name"),
        rs.getObject("requested_at", LocalDateTime.class),
        rs.getLong("requested_by"),
        rs.getObject("issued_at", LocalDateTime.class),
        (Long) rs.getObject("issued_by", Long.class),
        rs.getObject("received_at", LocalDateTime.class),
        rs.getInt("version"));
  }
}
