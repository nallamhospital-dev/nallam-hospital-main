package com.nallam.hms.common.orders.infrastructure;

import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import com.nallam.hms.common.orders.api.OrderEnums.ItemStatus;
import com.nallam.hms.common.orders.api.OrderEnums.OrderStatus;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import com.nallam.hms.common.orders.api.OrderEnums.Source;
import com.nallam.hms.common.orders.api.OrderService.ItemView;
import com.nallam.hms.common.orders.api.OrderService.NewItem;
import com.nallam.hms.common.orders.api.OrderService.NewOrder;
import com.nallam.hms.common.orders.api.OrderService.OrderView;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for orders and order_items; the only class that touches them. */
@Repository
public class OrderStore {

  /** A line with the order it belongs to, for a status move. */
  public record Line(long id, long orderId, ItemStatus status, int version) {}

  private final JdbcClient jdbc;

  OrderStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long insert(String orderNo, NewOrder o, LocalDateTime at, long by, LocalDate day) {
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO orders (order_no, patient_id, source, op_visit_id, admission_id,
              doctor_id, referral_doctor_id, priority, rx_file_id, ordered_at, ordered_by,
              business_date, status)
            VALUES (:no, :patient, :source, :visit, :admission, :doctor, :referral, :priority,
              :rx, :at, :by, :day, 'OPEN')
            """)
        .param("no", orderNo)
        .param("patient", o.patientId())
        .param("source", o.source().name())
        .param("visit", o.opVisitId())
        .param("admission", o.admissionId())
        .param("doctor", o.doctorId())
        .param("referral", o.referralDoctorId())
        .param("priority", o.priority().name())
        .param("rx", o.rxFileId())
        .param("at", at)
        .param("by", by)
        .param("day", day)
        .update(key, "id");
    long id = key.getKeyAs(Number.class).longValue();
    int line = 1;
    for (NewItem it : o.items()) {
      jdbc.sql(
              """
              INSERT INTO order_items (order_id, line_no, item_kind, tariff_id, item_id, qty,
                dosage, status)
              VALUES (:order, :line, :kind, :tariff, :item, :qty, :dosage, 'REQUESTED')
              """)
          .param("order", id)
          .param("line", line++)
          .param("kind", it.kind().name())
          .param("tariff", it.tariffId())
          .param("item", it.itemId())
          .param("qty", it.qty())
          .param(
              "dosage", it.dosage() == null || it.dosage().isBlank() ? null : it.dosage().strip())
          .update();
    }
    return id;
  }

  public Optional<OrderView> find(long id) {
    Optional<OrderView> head =
        jdbc.sql("SELECT * FROM orders WHERE id = :id")
            .param("id", id)
            .query(
                (rs, row) ->
                    new OrderView(
                        rs.getLong("id"),
                        rs.getString("order_no"),
                        rs.getLong("patient_id"),
                        Source.valueOf(rs.getString("source")),
                        (Long) rs.getObject("op_visit_id", Long.class),
                        (Long) rs.getObject("admission_id", Long.class),
                        (Long) rs.getObject("doctor_id", Long.class),
                        (Long) rs.getObject("referral_doctor_id", Long.class),
                        Priority.valueOf(rs.getString("priority")),
                        (Long) rs.getObject("rx_file_id", Long.class),
                        rs.getObject("ordered_at", LocalDateTime.class),
                        rs.getLong("ordered_by"),
                        OrderStatus.valueOf(rs.getString("status")),
                        List.of()))
            .optional();
    return head.map(
        o ->
            new OrderView(
                o.id(),
                o.orderNo(),
                o.patientId(),
                o.source(),
                o.opVisitId(),
                o.admissionId(),
                o.doctorId(),
                o.referralDoctorId(),
                o.priority(),
                o.rxFileId(),
                o.orderedAt(),
                o.orderedBy(),
                o.status(),
                items(o.id())));
  }

  public List<Long> openWith(ItemKind kind, long patientId) {
    return jdbc.sql(
            """
            SELECT DISTINCT o.id FROM orders o JOIN order_items i ON i.order_id = o.id
            WHERE o.patient_id = :p AND o.status = 'OPEN' AND i.item_kind = :k
              AND i.status NOT IN ('COMPLETED', 'CANCELLED')
            ORDER BY o.id
            """)
        .param("p", patientId)
        .param("k", kind.name())
        .query(Long.class)
        .list();
  }

  public Optional<Line> lockLine(long itemId) {
    return jdbc.sql(
            "SELECT id, order_id, status, version FROM order_items WHERE id = :id FOR UPDATE")
        .param("id", itemId)
        .query(
            (rs, row) ->
                new Line(
                    rs.getLong(1),
                    rs.getLong(2),
                    ItemStatus.valueOf(rs.getString(3)),
                    rs.getInt(4)))
        .optional();
  }

  public boolean moveLine(Line line, ItemStatus to, LocalDateTime at, long by) {
    boolean done = to == ItemStatus.COMPLETED;
    return jdbc.sql(
                """
                UPDATE order_items SET status = :to, completed_at = :at, completed_by = :by,
                  version = version + 1
                WHERE id = :id AND version = :version AND status = :from
                """)
            .param("to", to.name())
            .param("at", done ? at : null)
            .param("by", done ? by : null)
            .param("id", line.id())
            .param("version", line.version())
            .param("from", line.status().name())
            .update()
        == 1;
  }

  public List<ItemStatus> lineStatuses(long orderId) {
    return jdbc.sql("SELECT status FROM order_items WHERE order_id = :o")
        .param("o", orderId)
        .query((rs, row) -> ItemStatus.valueOf(rs.getString(1)))
        .list();
  }

  /** An item with its order's patient, locked for a billing or counter step (D-056). */
  public record Held(
      long id, long orderId, long patientId, ItemKind kind, Long tariffId, ItemStatus status) {}

  public List<Held> lockItems(Collection<Long> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            SELECT i.id, i.order_id, o.patient_id, i.item_kind, i.tariff_id, i.status
            FROM order_items i JOIN orders o ON o.id = i.order_id
            WHERE i.id IN (:ids) ORDER BY i.id FOR UPDATE
            """)
        .param("ids", ids)
        .query(
            (rs, row) ->
                new Held(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getLong(3),
                    ItemKind.valueOf(rs.getString(4)),
                    (Long) rs.getObject(5, Long.class),
                    ItemStatus.valueOf(rs.getString(6))))
        .list();
  }

  public void linkToBillLine(long itemId, long billLineId) {
    jdbc.sql("UPDATE order_items SET bill_line_id = :line WHERE id = :id AND bill_line_id IS NULL")
        .param("line", billLineId)
        .param("id", itemId)
        .update();
  }

  /** The items charged on these bill lines that are in one of these states, oldest first. */
  public List<Long> itemsOnBillLines(Collection<Long> billLineIds, Collection<ItemStatus> states) {
    if (billLineIds.isEmpty() || states.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            SELECT id FROM order_items
            WHERE bill_line_id IN (:lines) AND status IN (:states) ORDER BY id
            """)
        .param("lines", billLineIds)
        .param("states", states.stream().map(Enum::name).toList())
        .query(Long.class)
        .list();
  }

  public void setDoneNotes(long itemId, String notes) {
    jdbc.sql("UPDATE order_items SET done_notes = :n WHERE id = :id")
        .param("n", notes)
        .param("id", itemId)
        .update();
  }

  public void setWithdrawReason(long itemId, String reason) {
    jdbc.sql("UPDATE order_items SET withdraw_reason = :r WHERE id = :id")
        .param("r", reason)
        .param("id", itemId)
        .update();
  }

  public void setStatus(long orderId, OrderStatus status) {
    jdbc.sql("UPDATE orders SET status = :s WHERE id = :id")
        .param("s", status.name())
        .param("id", orderId)
        .update();
  }

  private List<ItemView> items(long orderId) {
    return jdbc.sql("SELECT * FROM order_items WHERE order_id = :o ORDER BY line_no")
        .param("o", orderId)
        .query(
            (rs, row) ->
                new ItemView(
                    rs.getLong("id"),
                    rs.getInt("line_no"),
                    ItemKind.valueOf(rs.getString("item_kind")),
                    (Long) rs.getObject("tariff_id", Long.class),
                    (Long) rs.getObject("item_id", Long.class),
                    rs.getBigDecimal("qty"),
                    rs.getString("dosage"),
                    ItemStatus.valueOf(rs.getString("status")),
                    rs.getObject("completed_at", LocalDateTime.class),
                    (Long) rs.getObject("completed_by", Long.class)))
        .list();
  }
}
