package com.nallam.hms.common.lab.infrastructure;

import com.nallam.hms.common.lab.infrastructure.LabResultStore.Signature;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Value;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Released reports: amendments, prints, hand-over and the notifiable register (slice L2d). */
@Repository
public class LabReportStore {

  public record ValueChange(String name, String from, String to) {}

  public record Amendment(
      long orderItemId,
      int no,
      String reason,
      List<ValueChange> changes,
      List<Value> prevValues,
      String prevSigner,
      LocalDateTime prevSignedAt,
      long by,
      LocalDateTime at) {}

  /** The visit as a report needs it. */
  public record VisitRow(
      long id,
      String sid,
      long patientId,
      String cameBy,
      Long doctorId,
      Boolean pregnant,
      boolean open,
      LocalDateTime collectedAt,
      LocalDateTime receivedAt,
      String credit,
      BigDecimal due,
      LocalDateTime handedOverAt,
      Long handedOverBy,
      String handedTo,
      String handedToName,
      String outsideDoctor) {}

  /** One message a member of staff opened in WhatsApp. */
  public record Delivery(
      long visitId, String kind, String toName, String recipient, LocalDateTime at, long by) {}

  public record DeskRow(
      long id,
      String sid,
      long patientId,
      Long doctorId,
      LocalDateTime createdAt,
      BigDecimal due,
      String credit,
      LocalDateTime handedOverAt,
      String handedTo,
      String handedToName,
      int live,
      int verified,
      LocalDateTime lastVerifiedAt,
      LocalDateTime lastAmendedAt,
      String tests,
      String tariffIds,
      String outsideDoctor,
      LocalDateTime lastSentAt) {}

  public record Notifiable(
      long orderItemId,
      long visitId,
      String sid,
      long patientId,
      String test,
      String program,
      String status,
      LocalDateTime positiveAt,
      LocalDateTime dueAt,
      String portalRef,
      String note,
      Long reportedBy,
      LocalDateTime reportedAt) {}

  private static final int MAX_DESK = 500;
  private static final int MAX_REGISTER = 1000;
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final JdbcClient jdbc;

  LabReportStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<VisitRow> visit(long id) {
    return jdbc.sql(
            """
            SELECT v.id, v.sid, v.patient_id, v.came_by, v.doctor_id, v.pregnant, v.status,
              (SELECT MIN(s.collected_at) FROM lab_samples s WHERE s.lab_visit_id = v.id),
              (SELECT MIN(s.received_at) FROM lab_samples s WHERE s.lab_visit_id = v.id),
              b.credit_status, COALESCE(b.payable - b.paid, 0), v.handed_over_at, v.handed_over_by,
              v.handed_to, v.handed_to_name, b.outside_doctor
            FROM lab_visits v LEFT JOIN bills b ON b.id = v.bill_id WHERE v.id = :id
            """)
        .param("id", id)
        .query(
            (rs, n) ->
                new VisitRow(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getLong(3),
                    rs.getString(4),
                    rs.getObject(5, Long.class),
                    rs.getObject(6, Boolean.class),
                    "OPEN".equals(rs.getString(7)),
                    rs.getObject(8, LocalDateTime.class),
                    rs.getObject(9, LocalDateTime.class),
                    rs.getString(10),
                    rs.getBigDecimal(11),
                    rs.getObject(12, LocalDateTime.class),
                    rs.getObject(13, Long.class),
                    rs.getString(14),
                    rs.getString(15),
                    rs.getString(16)))
        .optional();
  }

  public Map<Long, List<Amendment>> amendments(Collection<Long> itemIds) {
    if (itemIds.isEmpty()) {
      return Map.of();
    }
    return jdbc
        .sql(
            """
            SELECT order_item_id, amendment_no, reason, changes, prev_values, prev_signer,
              prev_signed_at, amended_by, amended_at
            FROM lab_report_amendments WHERE order_item_id IN (:ids)
            ORDER BY order_item_id, amendment_no
            """)
        .param("ids", itemIds)
        .query(
            (rs, n) ->
                new Amendment(
                    rs.getLong(1),
                    rs.getInt(2),
                    rs.getString(3),
                    Arrays.asList(JSON.readValue(rs.getString(4), ValueChange[].class)),
                    Arrays.asList(JSON.readValue(rs.getString(5), Value[].class)),
                    rs.getString(6),
                    rs.getObject(7, LocalDateTime.class),
                    rs.getLong(8),
                    rs.getObject(9, LocalDateTime.class)))
        .list()
        .stream()
        .collect(Collectors.groupingBy(Amendment::orderItemId));
  }

  /** False when the report changed since {@code version} was read. */
  public boolean amend(
      Amendment a, int version, Signature s, boolean critical, LocalDateTime criticalSince) {
    int updated =
        jdbc.sql(
                """
                UPDATE lab_result_sets SET amendment_no = :no, amended_at = :at, critical = :c,
                  critical_since = :since, signer_name = :name, signer_qualification = :q,
                  signer_reg_no = :reg, signature_file_id = :file, version = version + 1
                WHERE order_item_id = :i AND version = :version AND verified_at IS NOT NULL
                """)
            .param("no", a.no())
            .param("at", a.at())
            .param("c", critical)
            .param("since", criticalSince)
            .param("name", s.name())
            .param("q", s.qualification())
            .param("reg", s.regNo())
            .param("file", s.signatureFileId())
            .param("i", a.orderItemId())
            .param("version", version)
            .update();
    if (updated != 1) {
      return false;
    }
    jdbc.sql(
            """
            INSERT INTO lab_report_amendments (order_item_id, amendment_no, reason, changes,
              prev_values, prev_signer, prev_signed_at, amended_by, amended_at)
            VALUES (:i, :no, :reason, :changes, :prev, :signer, :signed, :by, :at)
            """)
        .param("i", a.orderItemId())
        .param("no", a.no())
        .param("reason", a.reason())
        .param("changes", JSON.writeValueAsString(a.changes()))
        .param("prev", JSON.writeValueAsString(a.prevValues()))
        .param("signer", a.prevSigner())
        .param("signed", a.prevSignedAt())
        .param("by", a.by())
        .param("at", a.at())
        .update();
    return true;
  }

  public void addDelivery(Delivery d) {
    jdbc.sql(
            """
            INSERT INTO lab_deliveries (lab_visit_id, channel, kind, to_name, recipient, status,
              sent_at, sent_by)
            VALUES (:v, 'WHATSAPP', :k, :n, :r, 'SENT_VIA_LINK', :at, :by)
            """)
        .param("v", d.visitId())
        .param("k", d.kind())
        .param("n", d.toName())
        .param("r", d.recipient())
        .param("at", d.at())
        .param("by", d.by())
        .update();
  }

  public List<Delivery> deliveries(long visitId) {
    return jdbc.sql(
            """
            SELECT lab_visit_id, kind, to_name, recipient, sent_at, sent_by FROM lab_deliveries
            WHERE lab_visit_id = :v ORDER BY id
            """)
        .param("v", visitId)
        .query(
            (rs, n) ->
                new Delivery(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getObject(5, LocalDateTime.class),
                    rs.getLong(6)))
        .list();
  }

  /** Names of the tests whose tube was rejected and is not drawn again yet. */
  public List<String> toRecollect(long visitId) {
    return jdbc.sql(
            """
            SELECT t.name FROM lab_samples s JOIN lab_sample_orders so ON so.sample_id = s.id
              JOIN order_items i ON i.id = so.order_item_id JOIN tariff t ON t.id = i.tariff_id
            WHERE s.lab_visit_id = :v AND s.rejected_count > 0 AND s.collected_at IS NULL
              AND i.status <> 'CANCELLED'
            ORDER BY i.id
            """)
        .param("v", visitId)
        .query(String.class)
        .list();
  }

  public void printed(long visitId) {
    jdbc.sql(
            """
            UPDATE lab_result_sets SET print_count = print_count + 1
            WHERE lab_visit_id = :v AND verified_at IS NOT NULL
            """)
        .param("v", visitId)
        .update();
  }

  public void handOver(
      long visitId,
      String to,
      String name,
      Boolean counselled,
      Boolean authorised,
      LocalDateTime at,
      long by) {
    jdbc.sql(
            """
            UPDATE lab_visits SET handed_over_at = :at, handed_over_by = :by, handed_to = :to,
              handed_to_name = :name, post_test_counselled = :c, authorisation_seen = :a,
              version = version + 1
            WHERE id = :id
            """)
        .param("at", at)
        .param("by", by)
        .param("to", to)
        .param("name", name)
        .param("c", counselled)
        .param("a", authorised)
        .param("id", visitId)
        .update();
  }

  /** Visits with at least one verified test; handed-over ones only since {@code since}. */
  public List<DeskRow> desk(LocalDateTime since) {
    return jdbc.sql(
            """
            SELECT v.id, v.sid, v.patient_id, v.doctor_id, v.created_at,
              COALESCE(MAX(b.payable - b.paid), 0), MAX(b.credit_status), v.handed_over_at,
              v.handed_to, v.handed_to_name, COUNT(i.id), COUNT(r.verified_at),
              MAX(r.verified_at) AS last_verified, MAX(r.amended_at),
              GROUP_CONCAT(t.code ORDER BY i.id SEPARATOR ', '),
              GROUP_CONCAT(DISTINCT t.id), MAX(b.outside_doctor),
              (SELECT MAX(d.sent_at) FROM lab_deliveries d
                WHERE d.lab_visit_id = v.id AND d.kind IN ('READY', 'AMENDED'))
            FROM lab_visits v
              JOIN lab_samples s ON s.lab_visit_id = v.id
              JOIN lab_sample_orders so ON so.sample_id = s.id
              JOIN order_items i ON i.id = so.order_item_id AND i.status <> 'CANCELLED'
              JOIN tariff t ON t.id = i.tariff_id
              LEFT JOIN lab_result_sets r ON r.order_item_id = i.id
              LEFT JOIN bills b ON b.id = v.bill_id
            WHERE v.status = 'OPEN' AND (v.handed_over_at IS NULL OR v.handed_over_at >= :since)
              AND EXISTS (SELECT 1 FROM lab_result_sets x
                WHERE x.lab_visit_id = v.id AND x.verified_at IS NOT NULL)
            GROUP BY v.id
            ORDER BY last_verified DESC LIMIT :max
            """)
        .param("since", since)
        .param("max", MAX_DESK)
        .query(
            (rs, n) ->
                new DeskRow(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getLong(3),
                    rs.getObject(4, Long.class),
                    rs.getObject(5, LocalDateTime.class),
                    rs.getBigDecimal(6),
                    rs.getString(7),
                    rs.getObject(8, LocalDateTime.class),
                    rs.getString(9),
                    rs.getString(10),
                    rs.getInt(11),
                    rs.getInt(12),
                    rs.getObject(13, LocalDateTime.class),
                    rs.getObject(14, LocalDateTime.class),
                    rs.getString(15),
                    rs.getString(16),
                    rs.getString(17),
                    rs.getObject(18, LocalDateTime.class)))
        .list();
  }

  /** True when this positive result is new on the register (or was withdrawn before). */
  public boolean positive(long itemId, String program, LocalDateTime at, LocalDateTime due) {
    Optional<String> status =
        jdbc.sql("SELECT status FROM lab_notifiables WHERE order_item_id = :i FOR UPDATE")
            .param("i", itemId)
            .query(String.class)
            .optional();
    if (status.isPresent() && !"WITHDRAWN".equals(status.get())) {
      return false;
    }
    jdbc.sql(
            status.isEmpty()
                ? """
                INSERT INTO lab_notifiables (order_item_id, program, status, positive_at, due_at)
                VALUES (:i, :p, 'PENDING', :at, :due)
                """
                : """
                UPDATE lab_notifiables SET program = :p, status = 'PENDING', positive_at = :at,
                  due_at = :due, overdue_told_at = NULL WHERE order_item_id = :i
                """)
        .param("i", itemId)
        .param("p", program)
        .param("at", at)
        .param("due", due)
        .update();
    return true;
  }

  /** Amended to a normal result before it was reported. */
  public void withdraw(long itemId) {
    jdbc.sql(
            """
            UPDATE lab_notifiables SET status = 'WITHDRAWN'
            WHERE order_item_id = :i AND status = 'PENDING'
            """)
        .param("i", itemId)
        .update();
  }

  public boolean reported(long itemId, String ref, String note, LocalDateTime at, long by) {
    return jdbc.sql(
                """
                UPDATE lab_notifiables SET status = 'REPORTED', portal_ref = :ref, note = :note,
                  reported_by = :by, reported_at = :at
                WHERE order_item_id = :i AND status = 'PENDING'
                """)
            .param("ref", ref)
            .param("note", note)
            .param("by", by)
            .param("at", at)
            .param("i", itemId)
            .update()
        == 1;
  }

  /** Waiting cases first, the nearest deadline on top, then the newest. */
  public List<Notifiable> register() {
    return jdbc.sql(
            NOTIFIABLES
                + """
                WHERE n.status <> 'WITHDRAWN'
                ORDER BY n.status = 'REPORTED', IF(n.status = 'PENDING', n.due_at, NULL),
                  n.positive_at DESC
                LIMIT :max
                """)
        .param("max", MAX_REGISTER)
        .query(LabReportStore::notifiable)
        .list();
  }

  public List<Notifiable> overdue(LocalDateTime now) {
    return jdbc.sql(
            NOTIFIABLES
                + " WHERE n.status = 'PENDING' AND n.due_at <= :now AND n.overdue_told_at IS NULL"
                + " ORDER BY n.due_at LIMIT 100")
        .param("now", now)
        .query(LabReportStore::notifiable)
        .list();
  }

  /** True for the one caller that may send the overdue alert. */
  public boolean claimOverdue(long itemId, LocalDateTime at) {
    return jdbc.sql(
                """
                UPDATE lab_notifiables SET overdue_told_at = :at
                WHERE order_item_id = :i AND status = 'PENDING' AND overdue_told_at IS NULL
                """)
            .param("at", at)
            .param("i", itemId)
            .update()
        == 1;
  }

  private static final String NOTIFIABLES =
      """
      SELECT n.order_item_id, v.id, v.sid, v.patient_id, t.name, n.program, n.status,
        n.positive_at, n.due_at, n.portal_ref, n.note, n.reported_by, n.reported_at
      FROM lab_notifiables n JOIN lab_result_sets r ON r.order_item_id = n.order_item_id
        JOIN lab_visits v ON v.id = r.lab_visit_id
        JOIN order_items i ON i.id = n.order_item_id JOIN tariff t ON t.id = i.tariff_id
      """;

  private static Notifiable notifiable(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    return new Notifiable(
        rs.getLong(1),
        rs.getLong(2),
        rs.getString(3),
        rs.getLong(4),
        rs.getString(5),
        rs.getString(6),
        rs.getString(7),
        rs.getObject(8, LocalDateTime.class),
        rs.getObject(9, LocalDateTime.class),
        rs.getString(10),
        rs.getString(11),
        rs.getObject(12, Long.class),
        rs.getObject(13, LocalDateTime.class));
  }
}
