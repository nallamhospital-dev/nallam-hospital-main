package com.nallam.hms.common.services.infrastructure;

import com.nallam.hms.common.bills.domain.BillStatus;
import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Read-only views over order items with the bill that charges them (D-056). Writes to these tables
 * stay in OrderStore and BillStore; this class only reads.
 */
@Repository
public class ServiceQueries {

  /** One order item with its order and, once billed, its bill and line rate. */
  public record Row(
      long itemId,
      ItemKind kind,
      ItemStatus status,
      Long tariffId,
      LocalDateTime completedAt,
      Long completedBy,
      String doneNotes,
      String withdrawReason,
      long orderId,
      String orderNo,
      long patientId,
      Long doctorId,
      LocalDateTime orderedAt,
      long orderedBy,
      Long billId,
      String billNo,
      BillStatus billStatus,
      String creditStatus,
      BigDecimal rate) {}

  private static final String SELECT =
      """
      SELECT i.id, i.item_kind, i.status, i.tariff_id, i.completed_at, i.completed_by,
        i.done_notes, i.withdraw_reason, o.id AS order_id, o.order_no, o.patient_id, o.doctor_id,
        o.ordered_at, o.ordered_by, b.id AS bill_id, b.bill_no, b.status AS bill_status,
        b.credit_status, l.rate
      FROM order_items i
        JOIN orders o ON o.id = i.order_id
        LEFT JOIN bill_lines l ON l.id = i.bill_line_id
        LEFT JOIN bills b ON b.id = l.bill_id
      """;

  /** A busy day has a few hundred services; this cap only guards against a runaway list. */
  private static final int MAX_ROWS = 2000;

  private final JdbcClient jdbc;

  ServiceQueries(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Service items still to do, plus the ones finished since {@code doneSince}. */
  public List<Row> worklist(LocalDateTime doneSince) {
    return jdbc.sql(
            SELECT
                + """
                WHERE i.item_kind = 'SERVICE'
                  AND (i.status IN ('REQUESTED', 'BILLED', 'PAID', 'IN_PROGRESS')
                    OR (i.status = 'COMPLETED' AND i.completed_at >= :since))
                ORDER BY o.ordered_at, i.id
                LIMIT :max
                """)
        .param("since", doneSince)
        .param("max", MAX_ROWS)
        .query(ServiceQueries::row)
        .list();
  }

  /** A patient's advised requests that still wait for a bill, for New Bill. */
  public List<Row> advised(long patientId) {
    return jdbc.sql(
            SELECT
                + """
                WHERE o.patient_id = :p AND i.status = 'REQUESTED'
                  AND i.item_kind IN ('SERVICE', 'LAB') AND i.tariff_id IS NOT NULL
                ORDER BY i.id
                LIMIT :max
                """)
        .param("p", patientId)
        .param("max", MAX_ROWS)
        .query(ServiceQueries::row)
        .list();
  }

  /** Every service and lab item ordered in the period, for the reconciliation. */
  public List<Row> ordered(LocalDate from, LocalDate to) {
    return jdbc.sql(
            SELECT
                + """
                WHERE i.item_kind IN ('SERVICE', 'LAB') AND i.tariff_id IS NOT NULL
                  AND o.business_date BETWEEN :from AND :to
                ORDER BY o.ordered_at, i.id
                """)
        .param("from", from)
        .param("to", to)
        .query(ServiceQueries::row)
        .list();
  }

  public Optional<Row> one(long itemId) {
    return jdbc.sql(SELECT + " WHERE i.id = :id")
        .param("id", itemId)
        .query(ServiceQueries::row)
        .optional();
  }

  private static Row row(ResultSet rs, int n) throws SQLException {
    String billStatus = rs.getString("bill_status");
    return new Row(
        rs.getLong("id"),
        ItemKind.valueOf(rs.getString("item_kind")),
        ItemStatus.valueOf(rs.getString("status")),
        (Long) rs.getObject("tariff_id", Long.class),
        rs.getObject("completed_at", LocalDateTime.class),
        (Long) rs.getObject("completed_by", Long.class),
        rs.getString("done_notes"),
        rs.getString("withdraw_reason"),
        rs.getLong("order_id"),
        rs.getString("order_no"),
        rs.getLong("patient_id"),
        (Long) rs.getObject("doctor_id", Long.class),
        rs.getObject("ordered_at", LocalDateTime.class),
        rs.getLong("ordered_by"),
        (Long) rs.getObject("bill_id", Long.class),
        rs.getString("bill_no"),
        billStatus == null ? null : BillStatus.valueOf(billStatus),
        rs.getString("credit_status"),
        rs.getBigDecimal("rate"));
  }
}
