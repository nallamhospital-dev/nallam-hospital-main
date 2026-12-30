package com.nallam.hms.common.lab.infrastructure;

import com.nallam.hms.common.lab.api.LabVisits.CameBy;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class LabVisitStore {

  public record Item(long orderItemId, long tariffId) {}

  public record NewVisit(
      String sid,
      String token,
      long billId,
      long patientId,
      CameBy cameBy,
      Long doctorId,
      Priority priority,
      String clinicalNotes,
      Long rxFileId,
      boolean consentNeeded,
      String counsellor,
      Boolean pregnant,
      LocalDateTime reportDueAt,
      LocalDate businessDate,
      LocalDateTime at,
      long by) {}

  public record Row(
      long id,
      String sid,
      String token,
      CameBy cameBy,
      Priority priority,
      String clinicalNotes,
      Long rxFileId,
      boolean consentNeeded,
      boolean consentGiven,
      Boolean pregnant,
      LocalDateTime reportDueAt,
      String status) {}

  public record TubeTest(String code, String container, String sampleType, String test) {}

  private static final String COLUMNS =
      "SELECT id, sid, token, came_by, priority, clinical_notes, rx_file_id, consent_needed,"
          + " consent_at, pregnant, report_due_at, status FROM lab_visits WHERE ";

  private final JdbcClient jdbc;

  LabVisitStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** The bill's lab tests, one row per unit, in the order they are printed. */
  public List<Item> labItems(long billId) {
    return jdbc.sql(
            """
            SELECT i.id, i.tariff_id FROM order_items i JOIN bill_lines l ON l.id = i.bill_line_id
            WHERE l.bill_id = :bill AND i.item_kind = 'LAB' ORDER BY l.line_no, i.id
            """)
        .param("bill", billId)
        .query((rs, n) -> new Item(rs.getLong(1), rs.getLong(2)))
        .list();
  }

  public long insert(NewVisit v) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO lab_visits (sid, token, bill_id, patient_id, came_by, doctor_id, priority,
              clinical_notes, rx_file_id, consent_needed, consent_counsellor, consent_at,
              consent_by, pregnant, report_due_at, status, business_date, created_at, created_by)
            VALUES (:sid, :token, :bill, :patient, :cameBy, :doctor, :priority, :notes, :rx,
              :consentNeeded, :counsellor, :consentAt, :consentBy, :pregnant, :due, 'OPEN', :day,
              :at, :by)
            """)
        .param("sid", v.sid())
        .param("token", v.token())
        .param("bill", v.billId())
        .param("patient", v.patientId())
        .param("cameBy", v.cameBy().name())
        .param("doctor", v.doctorId())
        .param("priority", v.priority().name())
        .param("notes", v.clinicalNotes())
        .param("rx", v.rxFileId())
        .param("consentNeeded", v.consentNeeded())
        .param("counsellor", v.counsellor())
        .param("consentAt", v.counsellor() == null ? null : v.at())
        .param("consentBy", v.counsellor() == null ? null : v.by())
        .param("pregnant", v.pregnant())
        .param("due", v.reportDueAt())
        .param("day", v.businessDate())
        .param("at", v.at())
        .param("by", v.by())
        .update(key, "id");
    return key.getKeyAs(Number.class).longValue();
  }

  public void insertTube(
      long visitId, String code, String container, String sampleType, List<Item> items) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO lab_samples (lab_visit_id, tube_code, container, sample_type)
            VALUES (:visit, :code, :container, :sample)
            """)
        .param("visit", visitId)
        .param("code", code)
        .param("container", container)
        .param("sample", sampleType)
        .update(key, "id");
    long sampleId = key.getKeyAs(Number.class).longValue();
    for (Item i : items) {
      jdbc.sql("INSERT INTO lab_sample_orders (sample_id, order_item_id) VALUES (:s, :i)")
          .param("s", sampleId)
          .param("i", i.orderItemId())
          .update();
    }
  }

  public Optional<Row> ofBill(long billId) {
    return jdbc.sql(COLUMNS + "bill_id = :v")
        .param("v", billId)
        .query(LabVisitStore::row)
        .optional();
  }

  public Optional<Row> find(long id) {
    return jdbc.sql(COLUMNS + "id = :v").param("v", id).query(LabVisitStore::row).optional();
  }

  public List<TubeTest> tubes(long visitId) {
    return jdbc.sql(
            """
            SELECT s.tube_code, s.container, s.sample_type, t.name FROM lab_samples s
            JOIN lab_sample_orders o ON o.sample_id = s.id
            JOIN order_items i ON i.id = o.order_item_id JOIN tariff t ON t.id = i.tariff_id
            WHERE s.lab_visit_id = :visit ORDER BY s.id, i.id
            """)
        .param("visit", visitId)
        .query(
            (rs, n) ->
                new TubeTest(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
        .list();
  }

  /** Reads the latest saved rows, so results entered a moment ago are seen. */
  public boolean hasResults(long billId) {
    return !jdbc.sql(
            """
            SELECT r.order_item_id FROM lab_result_sets r JOIN lab_visits v ON v.id = r.lab_visit_id
            WHERE v.bill_id = :bill FOR SHARE
            """)
        .param("bill", billId)
        .query(Long.class)
        .list()
        .isEmpty();
  }

  public boolean makeStat(long billId) {
    return jdbc.sql(
                """
                UPDATE lab_visits SET priority = 'STAT', version = version + 1
                WHERE bill_id = :bill AND status = 'OPEN' AND priority <> 'STAT'
                """)
            .param("bill", billId)
            .update()
        == 1;
  }

  public boolean cancel(long billId) {
    return jdbc.sql(
                """
                UPDATE lab_visits SET status = 'CANCELLED', version = version + 1
                WHERE bill_id = :bill AND status = 'OPEN'
                """)
            .param("bill", billId)
            .update()
        == 1;
  }

  /** False when the visit needs no consent, already has it or was cancelled. */
  public boolean giveConsent(long id, String counsellor, LocalDateTime at, long by) {
    return jdbc.sql(
                """
                UPDATE lab_visits SET consent_counsellor = :who, consent_at = :at, consent_by = :by,
                  version = version + 1
                WHERE id = :id AND consent_needed AND consent_at IS NULL AND status = 'OPEN'
                """)
            .param("who", counsellor)
            .param("at", at)
            .param("by", by)
            .param("id", id)
            .update()
        == 1;
  }

  public void addPrescription(long fileId, long patientId, LocalDateTime at, long by) {
    jdbc.sql(
            """
            INSERT INTO lab_prescriptions (file_id, patient_id, uploaded_at, uploaded_by)
            VALUES (:file, :patient, :at, :by)
            """)
        .param("file", fileId)
        .param("patient", patientId)
        .param("at", at)
        .param("by", by)
        .update();
  }

  public boolean isPrescriptionOf(long fileId, long patientId) {
    return jdbc.sql(
                "SELECT COUNT(*) FROM lab_prescriptions WHERE file_id = :file AND patient_id = :p")
            .param("file", fileId)
            .param("p", patientId)
            .query(Long.class)
            .single()
        == 1;
  }

  private static Row row(ResultSet rs, int n) throws SQLException {
    return new Row(
        rs.getLong("id"),
        rs.getString("sid"),
        rs.getString("token"),
        CameBy.valueOf(rs.getString("came_by")),
        Priority.valueOf(rs.getString("priority")),
        rs.getString("clinical_notes"),
        (Long) rs.getObject("rx_file_id", Long.class),
        rs.getBoolean("consent_needed"),
        rs.getObject("consent_at", LocalDateTime.class) != null,
        (Boolean) rs.getObject("pregnant", Boolean.class),
        rs.getObject("report_due_at", LocalDateTime.class),
        rs.getString("status"));
  }
}
