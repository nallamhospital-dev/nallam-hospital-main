package com.nallam.hms.common.lab.infrastructure;

import com.nallam.hms.common.lab.api.LabVisits.CameBy;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The collection desk's reads and writes (docs/modules/07-lab-part2.md slice L2a). */
@Repository
public class LabDeskStore {

  /** One visit as the desk sees it, with the bill facts the payment gate needs. */
  public record DeskRow(
      long id,
      String sid,
      String token,
      String tokenStatus,
      LocalDateTime calledAt,
      long patientId,
      Priority priority,
      CameBy cameBy,
      Long doctorId,
      String clinicalNotes,
      LocalDateTime createdAt,
      LocalDateTime reportDueAt,
      java.time.LocalDate businessDate,
      boolean open,
      Long billId,
      String billNo,
      String billStatus,
      String credit,
      boolean released,
      int tubes,
      int collected,
      int onTheWay,
      int toEnter,
      int toVerify,
      boolean critical,
      LocalDateTime enteredSince,
      int version) {}

  public record TubeRow(
      long visitId,
      long id,
      String code,
      String container,
      String sampleType,
      LocalDateTime collectedAt,
      LocalDateTime receivedAt,
      String test,
      String testCode) {}

  /** A busy day has a few hundred lab visits; the cap only guards against a runaway list. */
  private static final int MAX_ROWS = 2000;

  private static final String SELECT =
      """
      SELECT v.id, v.sid, v.token, v.token_status, v.called_at, v.patient_id, v.priority,
        v.came_by, v.doctor_id, v.clinical_notes, v.created_at, v.report_due_at,
        v.business_date,
        v.status = 'OPEN' AS open, v.bill_id, b.bill_no, b.status AS bill_status, b.credit_status,
        v.version,
        NOT EXISTS (
          SELECT 1 FROM lab_samples s JOIN lab_sample_orders so ON so.sample_id = s.id
          JOIN order_items i ON i.id = so.order_item_id
          WHERE s.lab_visit_id = v.id
            AND i.status NOT IN ('PAID', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')) AS released,
        (SELECT COUNT(*) FROM lab_samples s WHERE s.lab_visit_id = v.id) AS tubes,
        (SELECT COUNT(*) FROM lab_samples s
          WHERE s.lab_visit_id = v.id AND s.collected_at IS NOT NULL) AS collected,
        (SELECT COUNT(*) FROM lab_samples s WHERE s.lab_visit_id = v.id
          AND s.collected_at IS NOT NULL AND s.received_at IS NULL) AS on_the_way,
        (SELECT COUNT(*) FROM lab_samples s JOIN lab_sample_orders so ON so.sample_id = s.id
          JOIN order_items i ON i.id = so.order_item_id
          WHERE s.lab_visit_id = v.id AND s.received_at IS NOT NULL AND i.status <> 'CANCELLED'
            AND NOT EXISTS (SELECT 1 FROM lab_result_sets r WHERE r.order_item_id = i.id)) AS to_enter,
        (SELECT COUNT(*) FROM lab_result_sets r
          WHERE r.lab_visit_id = v.id AND r.verified_at IS NULL) AS to_verify,
        EXISTS (SELECT 1 FROM lab_result_sets r WHERE r.lab_visit_id = v.id
          AND r.verified_at IS NULL AND r.critical) AS critical,
        (SELECT MIN(r.entered_at) FROM lab_result_sets r
          WHERE r.lab_visit_id = v.id AND r.verified_at IS NULL) AS entered_since
      FROM lab_visits v LEFT JOIN bills b ON b.id = v.bill_id
      """;

  private final JdbcClient jdbc;

  LabDeskStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Open visits that still have a tube to draw or a tube on its way to the bench. */
  public List<DeskRow> waiting() {
    return jdbc.sql(
            SELECT
                + """
                WHERE v.status = 'OPEN' AND (EXISTS (
                  SELECT 1 FROM lab_samples s WHERE s.lab_visit_id = v.id
                    AND (s.collected_at IS NULL OR s.received_at IS NULL))
                  OR EXISTS (
                  SELECT 1 FROM lab_samples s JOIN lab_sample_orders so ON so.sample_id = s.id
                    JOIN order_items i ON i.id = so.order_item_id
                  WHERE s.lab_visit_id = v.id AND s.received_at IS NOT NULL
                    AND i.status <> 'CANCELLED'
                    AND NOT EXISTS (SELECT 1 FROM lab_result_sets r WHERE r.order_item_id = i.id))
                  OR EXISTS (SELECT 1 FROM lab_result_sets r
                    WHERE r.lab_visit_id = v.id AND r.verified_at IS NULL))
                ORDER BY v.id
                LIMIT :max
                """)
        .param("max", MAX_ROWS)
        .query(LabDeskStore::row)
        .list();
  }

  public Optional<DeskRow> find(long visitId) {
    return jdbc.sql(SELECT + "WHERE v.id = :id")
        .param("id", visitId)
        .query(LabDeskStore::row)
        .optional();
  }

  public Optional<Long> visitOfTube(String code) {
    return jdbc.sql("SELECT lab_visit_id FROM lab_samples WHERE tube_code = :c")
        .param("c", code)
        .query(Long.class)
        .optional();
  }

  public List<TubeRow> tubes(Collection<Long> visitIds) {
    if (visitIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            SELECT s.lab_visit_id, s.id, s.tube_code, s.container, s.sample_type, s.collected_at,
              s.received_at, t.name, t.code
            FROM lab_samples s JOIN lab_sample_orders so ON so.sample_id = s.id
              JOIN order_items i ON i.id = so.order_item_id JOIN tariff t ON t.id = i.tariff_id
            WHERE s.lab_visit_id IN (:ids)
            ORDER BY s.lab_visit_id, s.id, i.id
            """)
        .param("ids", visitIds)
        .query(
            (rs, n) ->
                new TubeRow(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getObject(6, LocalDateTime.class),
                    rs.getObject(7, LocalDateTime.class),
                    rs.getString(8),
                    rs.getString(9)))
        .list();
  }

  /** False when the tube was already collected (a second scan changes nothing). */
  public boolean collect(long visitId, String code, LocalDateTime at, long by) {
    return jdbc.sql(
                """
                UPDATE lab_samples SET collected_at = :at, collected_by = :by, version = version + 1
                WHERE lab_visit_id = :visit AND tube_code = :code AND collected_at IS NULL
                """)
            .param("at", at)
            .param("by", by)
            .param("visit", visitId)
            .param("code", code)
            .update()
        == 1;
  }

  /** The token is done once every tube of the visit is drawn. */
  public void finishTokenIfAllDrawn(long visitId) {
    jdbc.sql(
            """
            UPDATE lab_visits SET token_status = 'DONE', version = version + 1
            WHERE id = :id AND token_status <> 'DONE' AND NOT EXISTS (
              SELECT 1 FROM lab_samples s WHERE s.lab_visit_id = :id AND s.collected_at IS NULL)
            """)
        .param("id", visitId)
        .update();
  }

  /** False when the visit changed since {@code version} was read or the token is already done. */
  public boolean call(long visitId, int version, LocalDateTime at, long by) {
    return jdbc.sql(
                """
                UPDATE lab_visits SET token_status = 'CALLED', called_at = :at, called_by = :by,
                  version = version + 1
                WHERE id = :id AND version = :version AND status = 'OPEN' AND token_status <> 'DONE'
                """)
            .param("at", at)
            .param("by", by)
            .param("id", visitId)
            .param("version", version)
            .update()
        == 1;
  }

  private static DeskRow row(ResultSet rs, int n) throws SQLException {
    return new DeskRow(
        rs.getLong("id"),
        rs.getString("sid"),
        rs.getString("token"),
        rs.getString("token_status"),
        rs.getObject("called_at", LocalDateTime.class),
        rs.getLong("patient_id"),
        Priority.valueOf(rs.getString("priority")),
        CameBy.valueOf(rs.getString("came_by")),
        rs.getObject("doctor_id", Long.class),
        rs.getString("clinical_notes"),
        rs.getObject("created_at", LocalDateTime.class),
        rs.getObject("report_due_at", LocalDateTime.class),
        rs.getObject("business_date", java.time.LocalDate.class),
        rs.getBoolean("open"),
        rs.getObject("bill_id", Long.class),
        rs.getString("bill_no"),
        rs.getString("bill_status"),
        rs.getString("credit_status"),
        rs.getBoolean("released"),
        rs.getInt("tubes"),
        rs.getInt("collected"),
        rs.getInt("on_the_way"),
        rs.getInt("to_enter"),
        rs.getInt("to_verify"),
        rs.getBoolean("critical"),
        rs.getObject("entered_since", LocalDateTime.class),
        rs.getInt("version"));
  }
}
