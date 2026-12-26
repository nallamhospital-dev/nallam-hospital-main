package com.nallam.hms.op.infrastructure;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for OP visits, the token counter, case sheets, prescriptions and advised tests. */
@Repository
public class VisitStore {

  public record Visit(
      long id,
      long patientId,
      long doctorId,
      long departmentId,
      LocalDate businessDate,
      int tokenNo,
      String token,
      int queueOrder,
      String visitType,
      boolean emergency,
      BigDecimal fee,
      Long billId,
      String status,
      int skips,
      String vitals,
      LocalDateTime vitalsAt,
      LocalDateTime calledAt,
      LocalDateTime completedAt,
      String cancelReason,
      String admitReason,
      int sheetPrints,
      LocalDateTime createdAt,
      long createdBy,
      int version) {}

  public record NewVisit(
      long patientId,
      long doctorId,
      long departmentId,
      LocalDate businessDate,
      int tokenNo,
      String token,
      String visitType,
      boolean emergency,
      BigDecimal fee,
      LocalDateTime createdAt,
      long createdBy) {}

  public record Sheet(
      long visitId,
      String complaints,
      String history,
      String examination,
      String diagnosis,
      String advice,
      LocalDate followUpDate,
      boolean locked,
      Long drugOrderId,
      Long testOrderId,
      Long testBillId,
      LocalDateTime updatedAt,
      int version) {}

  public record RxLine(
      int lineNo,
      long itemId,
      String itemName,
      String dose,
      String frequency,
      int days,
      String instructions,
      BigDecimal qty) {}

  public record TestLine(int lineNo, long tariffId, String name) {}

  public record Filter(
      LocalDate from, LocalDate to, Long doctorId, String status, String visitType, String q) {}

  private static final String COLUMNS =
      "v.id, v.patient_id, v.doctor_id, v.department_id, v.business_date, v.token_no, v.token,"
          + " v.queue_order, v.visit_type, v.emergency, v.fee, v.bill_id, v.status, v.skips,"
          + " v.vitals, v.vitals_at, v.called_at, v.completed_at, v.cancel_reason, v.admit_reason,"
          + " v.sheet_prints, v.created_at, v.created_by, v.version";

  private final JdbcClient jdbc;

  VisitStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Next token number for the doctor and day; the upsert holds the row lock until commit. */
  public int nextToken(long doctorId, LocalDate day) {
    jdbc.sql(
            "INSERT INTO op_token_counters (doctor_id, business_date, last_no) VALUES (:d, :day, 1)"
                + " ON DUPLICATE KEY UPDATE last_no = last_no + 1")
        .param("d", doctorId)
        .param("day", day)
        .update();
    return jdbc.sql(
            "SELECT last_no FROM op_token_counters WHERE doctor_id = :d AND business_date = :day")
        .param("d", doctorId)
        .param("day", day)
        .query(Integer.class)
        .single();
  }

  public long insert(NewVisit v) {
    GeneratedKeyHolder keys = new GeneratedKeyHolder();
    jdbc.sql(
            "INSERT INTO op_visits (patient_id, doctor_id, department_id, business_date, token_no,"
                + " token, queue_order, visit_type, emergency, fee, status, created_at, created_by)"
                + " VALUES (:p, :d, :dep, :day, :no, :token, :ord, :type, :em, :fee, 'WAITING',"
                + " :at, :by)")
        .param("p", v.patientId())
        .param("d", v.doctorId())
        .param("dep", v.departmentId())
        .param("day", v.businessDate())
        .param("no", v.tokenNo())
        .param("token", v.token())
        .param("ord", v.tokenNo() * 1000)
        .param("type", v.visitType())
        .param("em", v.emergency())
        .param("fee", v.fee())
        .param("at", v.createdAt())
        .param("by", v.createdBy())
        .update(keys, "id");
    return keys.getKeyAs(Number.class).longValue();
  }

  public void setBill(long id, long billId) {
    jdbc.sql("UPDATE op_visits SET bill_id = :b WHERE id = :id")
        .param("b", billId)
        .param("id", id)
        .update();
  }

  public Optional<Visit> find(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM op_visits v WHERE v.id = :id")
        .param("id", id)
        .query(VisitStore::visit)
        .optional();
  }

  public Optional<Visit> lock(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM op_visits v WHERE v.id = :id FOR UPDATE")
        .param("id", id)
        .query(VisitStore::visit)
        .optional();
  }

  /** The day's visits, every doctor or one, in queue order (emergency first). */
  public List<Visit> day(LocalDate day, Long doctorId) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM op_visits v WHERE v.business_date = :day"
                + (doctorId == null ? "" : " AND v.doctor_id = :d")
                + " ORDER BY v.emergency DESC, v.queue_order, v.id")
        .param("day", day)
        .param("d", doctorId)
        .query(VisitStore::visit)
        .list();
  }

  public List<Visit> openFor(long patientId, LocalDate day) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM op_visits v WHERE v.patient_id = :p AND v.business_date = :day"
                + " AND v.status IN ('WAITING', 'VITALS_DONE', 'IN_CONSULTATION')")
        .param("p", patientId)
        .param("day", day)
        .query(VisitStore::visit)
        .list();
  }

  /** Charged consultations since {@code since}: candidates for the free-return rule. */
  public List<Visit> chargedSince(long patientId, LocalDateTime since) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM op_visits v WHERE v.patient_id = :p AND v.created_at >= :since"
                + " AND v.visit_type <> 'FOLLOW_UP' AND v.status <> 'CANCELLED' AND v.fee > 0")
        .param("p", patientId)
        .param("since", since)
        .query(VisitStore::visit)
        .list();
  }

  public boolean seenBefore(long patientId, long doctorId) {
    return jdbc.sql(
                "SELECT COUNT(*) FROM op_visits WHERE patient_id = :p AND doctor_id = :d"
                    + " AND status <> 'CANCELLED'")
            .param("p", patientId)
            .param("d", doctorId)
            .query(Long.class)
            .single()
        > 0;
  }

  public List<Visit> history(long patientId, int limit) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM op_visits v WHERE v.patient_id = :p ORDER BY v.created_at DESC LIMIT :n")
        .param("p", patientId)
        .param("n", limit)
        .query(VisitStore::visit)
        .list();
  }

  public long patientsSeen(LocalDate from, LocalDate to) {
    return jdbc.sql(
            "SELECT COUNT(DISTINCT patient_id) FROM op_visits"
                + " WHERE business_date BETWEEN :from AND :to AND status <> 'CANCELLED'")
        .param("from", from)
        .param("to", to)
        .query(Long.class)
        .single();
  }

  public boolean setStatus(Visit was, String to, LocalDateTime calledAt, LocalDateTime doneAt) {
    return jdbc.sql(
                "UPDATE op_visits SET status = :s, called_at = COALESCE(:c, called_at),"
                    + " completed_at = COALESCE(:done, completed_at), version = version + 1"
                    + " WHERE id = :id AND version = :v")
            .param("s", to)
            .param("c", calledAt)
            .param("done", doneAt)
            .param("id", was.id())
            .param("v", was.version())
            .update()
        == 1;
  }

  public boolean skip(Visit was, int queueOrder, String status) {
    return jdbc.sql(
                "UPDATE op_visits SET queue_order = :o, skips = skips + 1, status = :s,"
                    + " version = version + 1 WHERE id = :id AND version = :v")
            .param("o", queueOrder)
            .param("s", status)
            .param("id", was.id())
            .param("v", was.version())
            .update()
        == 1;
  }

  public boolean restore(Visit was, int queueOrder) {
    return jdbc.sql(
                "UPDATE op_visits SET queue_order = :o, skips = 0, status = 'WAITING',"
                    + " version = version + 1 WHERE id = :id AND version = :v")
            .param("o", queueOrder)
            .param("id", was.id())
            .param("v", was.version())
            .update()
        == 1;
  }

  public boolean cancel(Visit was, String reason) {
    return jdbc.sql(
                "UPDATE op_visits SET status = 'CANCELLED', cancel_reason = :r,"
                    + " version = version + 1 WHERE id = :id AND version = :v")
            .param("r", reason)
            .param("id", was.id())
            .param("v", was.version())
            .update()
        == 1;
  }

  public boolean referIp(Visit was, String reason, LocalDateTime at) {
    return jdbc.sql(
                "UPDATE op_visits SET status = 'REFERRED_IP', admit_reason = :r,"
                    + " completed_at = :at, version = version + 1 WHERE id = :id AND version = :v")
            .param("r", reason)
            .param("at", at)
            .param("id", was.id())
            .param("v", was.version())
            .update()
        == 1;
  }

  public boolean saveVitals(Visit was, String json, String status, long by, LocalDateTime at) {
    return jdbc.sql(
                "UPDATE op_visits SET vitals = :j, vitals_by = :by, vitals_at = :at, status = :s,"
                    + " version = version + 1 WHERE id = :id AND version = :v")
            .param("j", json)
            .param("by", by)
            .param("at", at)
            .param("s", status)
            .param("id", was.id())
            .param("v", was.version())
            .update()
        == 1;
  }

  public int printed(long id) {
    jdbc.sql("UPDATE op_visits SET sheet_prints = sheet_prints + 1 WHERE id = :id")
        .param("id", id)
        .update();
    return jdbc.sql("SELECT sheet_prints FROM op_visits WHERE id = :id")
        .param("id", id)
        .query(Integer.class)
        .single();
  }

  public List<Visit> register(Filter f, int page, int size) {
    return where(
            jdbc.sql(
                "SELECT "
                    + COLUMNS
                    + " FROM op_visits v JOIN patients p ON p.id = v.patient_id"
                    + clause(f)
                    + " ORDER BY v.created_at DESC, v.id DESC LIMIT :size OFFSET :off"),
            f)
        .param("size", size)
        .param("off", (long) page * size)
        .query(VisitStore::visit)
        .list();
  }

  public long count(Filter f) {
    return where(
            jdbc.sql(
                "SELECT COUNT(*) FROM op_visits v JOIN patients p ON p.id = v.patient_id"
                    + clause(f)),
            f)
        .query(Long.class)
        .single();
  }

  private static String clause(Filter f) {
    StringBuilder s = new StringBuilder(" WHERE v.business_date BETWEEN :from AND :to");
    if (f.doctorId() != null) {
      s.append(" AND v.doctor_id = :doctor");
    }
    if (f.status() != null) {
      s.append(" AND v.status = :status");
    }
    if (f.visitType() != null) {
      s.append(" AND v.visit_type = :type");
    }
    if (f.q() != null) {
      s.append(
          " AND (p.full_name LIKE :q OR p.uhid LIKE :q OR p.mobile LIKE :q OR v.token = :token)");
    }
    return s.toString();
  }

  private static JdbcClient.StatementSpec where(JdbcClient.StatementSpec spec, Filter f) {
    spec = spec.param("from", f.from()).param("to", f.to());
    if (f.doctorId() != null) {
      spec = spec.param("doctor", f.doctorId());
    }
    if (f.status() != null) {
      spec = spec.param("status", f.status());
    }
    if (f.visitType() != null) {
      spec = spec.param("type", f.visitType());
    }
    if (f.q() != null) {
      spec = spec.param("q", "%" + f.q() + "%").param("token", f.q());
    }
    return spec;
  }

  public Optional<Sheet> sheet(long visitId) {
    return jdbc.sql(
            "SELECT visit_id, complaints, history, examination, diagnosis, advice, follow_up_date,"
                + " locked, drug_order_id, test_order_id, test_bill_id, updated_at, version"
                + " FROM op_case_sheets WHERE visit_id = :id")
        .param("id", visitId)
        .query(
            (rs, n) ->
                new Sheet(
                    rs.getLong("visit_id"),
                    rs.getString("complaints"),
                    rs.getString("history"),
                    rs.getString("examination"),
                    rs.getString("diagnosis"),
                    rs.getString("advice"),
                    rs.getObject("follow_up_date", LocalDate.class),
                    rs.getBoolean("locked"),
                    (Long) rs.getObject("drug_order_id", Long.class),
                    (Long) rs.getObject("test_order_id", Long.class),
                    (Long) rs.getObject("test_bill_id", Long.class),
                    rs.getTimestamp("updated_at").toLocalDateTime(),
                    rs.getInt("version")))
        .optional();
  }

  public void saveSheet(Sheet s, long by) {
    jdbc.sql(
            "INSERT INTO op_case_sheets (visit_id, complaints, history, examination, diagnosis,"
                + " advice, follow_up_date, locked, updated_at, updated_by) VALUES (:id, :c, :h,"
                + " :e, :d, :a, :f, FALSE, :at, :by) ON DUPLICATE KEY UPDATE complaints = :c,"
                + " history = :h, examination = :e, diagnosis = :d, advice = :a,"
                + " follow_up_date = :f, updated_at = :at, updated_by = :by, version = version + 1")
        .param("id", s.visitId())
        .param("c", s.complaints())
        .param("h", s.history())
        .param("e", s.examination())
        .param("d", s.diagnosis())
        .param("a", s.advice())
        .param("f", s.followUpDate())
        .param("at", s.updatedAt())
        .param("by", by)
        .update();
  }

  public void lockSheet(long visitId, Long drugOrderId, Long testOrderId, Long testBillId) {
    jdbc.sql(
            "UPDATE op_case_sheets SET locked = TRUE, drug_order_id = :dr, test_order_id = :t,"
                + " test_bill_id = :b, version = version + 1 WHERE visit_id = :id")
        .param("dr", drugOrderId)
        .param("t", testOrderId)
        .param("b", testBillId)
        .param("id", visitId)
        .update();
  }

  public List<RxLine> prescription(long visitId) {
    return jdbc.sql(
            "SELECT line_no, item_id, item_name, dose, frequency, days, instructions, qty"
                + " FROM op_prescription_lines WHERE visit_id = :id ORDER BY line_no")
        .param("id", visitId)
        .query(
            (rs, n) ->
                new RxLine(
                    rs.getInt("line_no"),
                    rs.getLong("item_id"),
                    rs.getString("item_name"),
                    rs.getString("dose"),
                    rs.getString("frequency"),
                    rs.getInt("days"),
                    rs.getString("instructions"),
                    rs.getBigDecimal("qty")))
        .list();
  }

  public void replacePrescription(long visitId, List<RxLine> lines) {
    jdbc.sql("DELETE FROM op_prescription_lines WHERE visit_id = :id")
        .param("id", visitId)
        .update();
    for (RxLine l : lines) {
      jdbc.sql(
              "INSERT INTO op_prescription_lines (visit_id, line_no, item_id, item_name, dose,"
                  + " frequency, days, instructions, qty) VALUES (:v, :no, :item, :name, :dose,"
                  + " :freq, :days, :ins, :qty)")
          .param("v", visitId)
          .param("no", l.lineNo())
          .param("item", l.itemId())
          .param("name", l.itemName())
          .param("dose", l.dose())
          .param("freq", l.frequency())
          .param("days", l.days())
          .param("ins", l.instructions())
          .param("qty", l.qty())
          .update();
    }
  }

  public List<TestLine> tests(long visitId) {
    return jdbc.sql(
            "SELECT line_no, tariff_id, name FROM op_investigations WHERE visit_id = :id"
                + " ORDER BY line_no")
        .param("id", visitId)
        .query(
            (rs, n) ->
                new TestLine(rs.getInt("line_no"), rs.getLong("tariff_id"), rs.getString("name")))
        .list();
  }

  public void replaceTests(long visitId, List<TestLine> lines) {
    jdbc.sql("DELETE FROM op_investigations WHERE visit_id = :id").param("id", visitId).update();
    for (TestLine l : lines) {
      jdbc.sql(
              "INSERT INTO op_investigations (visit_id, line_no, tariff_id, name)"
                  + " VALUES (:v, :no, :t, :name)")
          .param("v", visitId)
          .param("no", l.lineNo())
          .param("t", l.tariffId())
          .param("name", l.name())
          .update();
    }
  }

  private static LocalDateTime time(ResultSet rs, String col) throws SQLException {
    Timestamp t = rs.getTimestamp(col);
    return t == null ? null : t.toLocalDateTime();
  }

  private static Visit visit(ResultSet rs, int row) throws SQLException {
    return new Visit(
        rs.getLong("id"),
        rs.getLong("patient_id"),
        rs.getLong("doctor_id"),
        rs.getLong("department_id"),
        rs.getObject("business_date", LocalDate.class),
        rs.getInt("token_no"),
        rs.getString("token"),
        rs.getInt("queue_order"),
        rs.getString("visit_type"),
        rs.getBoolean("emergency"),
        rs.getBigDecimal("fee"),
        rs.getObject("bill_id", Long.class),
        rs.getString("status"),
        rs.getInt("skips"),
        rs.getString("vitals"),
        time(rs, "vitals_at"),
        time(rs, "called_at"),
        time(rs, "completed_at"),
        rs.getString("cancel_reason"),
        rs.getString("admit_reason"),
        rs.getInt("sheet_prints"),
        time(rs, "created_at"),
        rs.getLong("created_by"),
        rs.getInt("version"));
  }
}
