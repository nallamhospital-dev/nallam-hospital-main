package com.nallam.hms.common.bills.infrastructure;

import com.nallam.hms.common.bills.api.BillKind;
import com.nallam.hms.common.bills.domain.BillStatus;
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

/** SQL for bills and bill_lines; the only class that touches them. */
@Repository
public class BillStore {

  public record Header(
      long id,
      String billNo,
      BillKind kind,
      long patientId,
      String patientUhid,
      String patientName,
      String patientGender,
      String patientAge,
      String patientMobile,
      String requestedBy,
      String outsideDoctor,
      BigDecimal gross,
      BigDecimal discount,
      String discountReason,
      BigDecimal net,
      BigDecimal roundOff,
      BigDecimal payable,
      BigDecimal paid,
      BigDecimal refunded,
      BillStatus status,
      Long approvalId,
      String cancelReason,
      BillStatus statusBefore,
      LocalDateTime createdAt,
      long createdBy,
      LocalDate businessDate,
      int version) {}

  public record Line(
      int lineNo,
      Long tariffId,
      String code,
      String name,
      String groupName,
      BigDecimal qty,
      BigDecimal rate,
      BigDecimal amount) {}

  public record NewHeader(
      String billNo,
      BillKind kind,
      long patientId,
      String patientUhid,
      String patientName,
      String patientGender,
      String patientAge,
      String patientMobile,
      String requestedBy,
      String outsideDoctor,
      BigDecimal gross,
      BigDecimal discount,
      String discountReason,
      BigDecimal net,
      BigDecimal roundOff,
      BigDecimal payable,
      BillStatus status,
      LocalDateTime createdAt,
      long createdBy,
      LocalDate businessDate) {}

  public record Filter(LocalDate from, LocalDate to, String q, BillStatus status) {}

  private static final String COLUMNS =
      "id, bill_no, kind, patient_id, patient_uhid, patient_name, patient_gender, patient_age,"
          + " patient_mobile, requested_by, outside_doctor, gross, discount, discount_reason, net,"
          + " round_off, payable, paid, refunded, status, approval_id, cancel_reason, status_before,"
          + " created_at, created_by, business_date, version";

  private final JdbcClient jdbc;

  BillStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long insert(NewHeader h, List<Line> lines) {
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO bills (bill_no, kind, patient_id, patient_uhid, patient_name, patient_gender,
              patient_age, patient_mobile, requested_by, outside_doctor, gross, discount,
              discount_reason, net, round_off, payable, status, created_at, created_by, business_date)
            VALUES (:no, :kind, :patient, :uhid, :name, :gender, :age, :mobile, :requestedBy,
              :outside, :gross, :discount, :reason, :net, :roundOff, :payable, :status, :at, :by, :day)
            """)
        .param("no", h.billNo())
        .param("kind", h.kind().name())
        .param("patient", h.patientId())
        .param("uhid", h.patientUhid())
        .param("name", h.patientName())
        .param("gender", h.patientGender())
        .param("age", h.patientAge())
        .param("mobile", h.patientMobile())
        .param("requestedBy", h.requestedBy())
        .param("outside", h.outsideDoctor())
        .param("gross", h.gross())
        .param("discount", h.discount())
        .param("reason", h.discountReason())
        .param("net", h.net())
        .param("roundOff", h.roundOff())
        .param("payable", h.payable())
        .param("status", h.status().name())
        .param("at", h.createdAt())
        .param("by", h.createdBy())
        .param("day", h.businessDate())
        .update(key, "id");
    long id = key.getKeyAs(Number.class).longValue();
    for (Line l : lines) {
      jdbc.sql(
              """
              INSERT INTO bill_lines (bill_id, line_no, tariff_id, code, name, group_name, qty, rate,
                amount)
              VALUES (:bill, :no, :tariff, :code, :name, :grp, :qty, :rate, :amount)
              """)
          .param("bill", id)
          .param("no", l.lineNo())
          .param("tariff", l.tariffId())
          .param("code", l.code())
          .param("name", l.name())
          .param("grp", l.groupName())
          .param("qty", l.qty())
          .param("rate", l.rate())
          .param("amount", l.amount())
          .update();
    }
    return id;
  }

  public Optional<Header> find(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM bills WHERE id = :id")
        .param("id", id)
        .query(BillStore::header)
        .optional();
  }

  public Optional<Header> findByNo(String billNo) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM bills WHERE bill_no = :no")
        .param("no", billNo)
        .query(BillStore::header)
        .optional();
  }

  public Optional<Header> lock(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM bills WHERE id = :id FOR UPDATE")
        .param("id", id)
        .query(BillStore::header)
        .optional();
  }

  public List<Line> lines(long billId) {
    return jdbc.sql(
            "SELECT line_no, tariff_id, code, name, group_name, qty, rate, amount FROM bill_lines"
                + " WHERE bill_id = :b ORDER BY line_no")
        .param("b", billId)
        .query(
            (rs, row) ->
                new Line(
                    rs.getInt(1),
                    (Long) rs.getObject(2, Long.class),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getBigDecimal(6),
                    rs.getBigDecimal(7),
                    rs.getBigDecimal(8)))
        .list();
  }

  /** Line number → bill_lines.id, so order items can point at the line that charges them. */
  public java.util.Map<Integer, Long> lineIds(long billId) {
    java.util.Map<Integer, Long> out = new java.util.HashMap<>();
    jdbc.sql("SELECT line_no, id FROM bill_lines WHERE bill_id = :b")
        .param("b", billId)
        .query(
            (org.springframework.jdbc.core.RowCallbackHandler)
                rs -> out.put(rs.getInt(1), rs.getLong(2)));
    return out;
  }

  public Long doctorId(long id) {
    return jdbc
        .sql("SELECT doctor_id FROM bills WHERE id = :id")
        .param("id", id)
        .query((rs, n) -> (Long) rs.getObject(1, Long.class))
        .stream()
        .filter(java.util.Objects::nonNull)
        .findFirst()
        .orElse(null);
  }

  public void setDoctor(long id, long doctorId) {
    jdbc.sql("UPDATE bills SET doctor_id = :d WHERE id = :id")
        .param("d", doctorId)
        .param("id", id)
        .update();
  }

  public void setApproval(long id, long approvalId) {
    jdbc.sql("UPDATE bills SET approval_id = :a WHERE id = :id")
        .param("a", approvalId)
        .param("id", id)
        .update();
  }

  /** Every change of money or status goes through here, guarded by version and status. */
  public boolean update(Header was, BillStatus to, BigDecimal paid, BigDecimal refunded) {
    return jdbc.sql(
                """
                UPDATE bills SET status = :to, paid = :paid, refunded = :refunded,
                  version = version + 1
                WHERE id = :id AND version = :version AND status = :from
                """)
            .param("to", to.name())
            .param("paid", paid)
            .param("refunded", refunded)
            .param("id", was.id())
            .param("version", was.version())
            .param("from", was.status().name())
            .update()
        == 1;
  }

  public boolean startCancel(Header was, String reason) {
    return jdbc.sql(
                """
                UPDATE bills SET status = 'CANCEL_PENDING', status_before = :before,
                  cancel_reason = :reason, version = version + 1
                WHERE id = :id AND version = :version AND status = :before
                """)
            .param("before", was.status().name())
            .param("reason", reason)
            .param("id", was.id())
            .param("version", was.version())
            .update()
        == 1;
  }

  /** A rejected discount: the bill stands at full price. */
  public boolean dropDiscount(Header was, BigDecimal net, BigDecimal roundOff, BigDecimal payable) {
    return jdbc.sql(
                """
                UPDATE bills SET status = 'UNPAID', discount = 0, net = :net, round_off = :roundOff,
                  payable = :payable, version = version + 1
                WHERE id = :id AND version = :version AND status = 'DISCOUNT_PENDING'
                """)
            .param("net", net)
            .param("roundOff", roundOff)
            .param("payable", payable)
            .param("id", was.id())
            .param("version", was.version())
            .update()
        == 1;
  }

  public record Credit(String type, String reason, String status, Long approvalId) {}

  /** Bills that still need the counter: money to take, refunds to pay, decisions waiting. */
  public List<Header> open() {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM bills WHERE status IN ('UNPAID', 'PARTIALLY_PAID', 'REFUND_DUE',"
                + " 'DISCOUNT_PENDING', 'CANCEL_PENDING') ORDER BY id LIMIT 500")
        .query(BillStore::header)
        .list();
  }

  public record Summary(
      long bills,
      BigDecimal gross,
      BigDecimal discount,
      BigDecimal payable,
      BigDecimal paid,
      BigDecimal outstanding,
      long cancelled,
      long onCredit) {}

  public Summary summary(LocalDate from, LocalDate to, Long createdBy) {
    return jdbc.sql(
            "SELECT COUNT(*), COALESCE(SUM(gross), 0), COALESCE(SUM(discount), 0),"
                + " COALESCE(SUM(CASE WHEN status = 'CANCELLED' THEN 0 ELSE payable END), 0),"
                + " COALESCE(SUM(paid - refunded), 0),"
                + " COALESCE(SUM(CASE WHEN status IN ('UNPAID', 'PARTIALLY_PAID') THEN payable - paid ELSE 0 END), 0),"
                + " SUM(CASE WHEN status = 'CANCELLED' THEN 1 ELSE 0 END),"
                + " SUM(CASE WHEN credit_type IS NOT NULL THEN 1 ELSE 0 END)"
                + " FROM bills WHERE business_date BETWEEN :from AND :to"
                + (createdBy == null ? "" : " AND created_by = :u"))
        .param("from", from)
        .param("to", to)
        .params(createdBy == null ? java.util.Map.of() : java.util.Map.of("u", createdBy))
        .query(
            (rs, row) ->
                new Summary(
                    rs.getLong(1),
                    rs.getBigDecimal(2),
                    rs.getBigDecimal(3),
                    rs.getBigDecimal(4),
                    rs.getBigDecimal(5),
                    rs.getBigDecimal(6),
                    rs.getLong(7),
                    rs.getLong(8)))
        .single();
  }

  public record Totals(long bills, BigDecimal billed, BigDecimal balance) {}

  public Totals patientTotals(long patientId) {
    return jdbc.sql(
            "SELECT COUNT(*), COALESCE(SUM(payable), 0),"
                + " COALESCE(SUM(CASE WHEN status IN ('UNPAID', 'PARTIALLY_PAID') THEN payable - paid ELSE 0 END), 0)"
                + " FROM bills WHERE patient_id = :p AND status NOT IN ('CANCELLED', 'REFUND_DUE')")
        .param("p", patientId)
        .query((rs, n) -> new Totals(rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3)))
        .single();
  }

  public List<Header> ofPatient(long patientId, int limit) {
    return jdbc.sql(
            "SELECT " + COLUMNS + " FROM bills WHERE patient_id = :p ORDER BY id DESC LIMIT :n")
        .param("p", patientId)
        .param("n", limit)
        .query(BillStore::header)
        .list();
  }

  public Credit credit(long id) {
    return jdbc.sql(
            "SELECT credit_type, credit_reason, credit_status, credit_approval_id FROM bills WHERE id = :id")
        .param("id", id)
        .query(
            (rs, row) ->
                new Credit(
                    rs.getString(1),
                    rs.getString(2),
                    rs.getString(3),
                    (Long) rs.getObject(4, Long.class)))
        .single();
  }

  /** Only once per bill: a credit or emergency mark cannot be replaced. */
  public boolean markCredit(long id, String type, String reason, String status) {
    return jdbc.sql(
                "UPDATE bills SET credit_type = :t, credit_reason = :r, credit_status = :s,"
                    + " version = version + 1 WHERE id = :id AND credit_type IS NULL")
            .param("t", type)
            .param("r", reason)
            .param("s", status)
            .param("id", id)
            .update()
        == 1;
  }

  public void setCreditApproval(long id, long approvalId) {
    jdbc.sql("UPDATE bills SET credit_approval_id = :a WHERE id = :id")
        .param("a", approvalId)
        .param("id", id)
        .update();
  }

  public boolean decideCredit(long id, String status) {
    return jdbc.sql(
                "UPDATE bills SET credit_status = :s, version = version + 1"
                    + " WHERE id = :id AND credit_status = 'PENDING'")
            .param("s", status)
            .param("id", id)
            .update()
        == 1;
  }

  public List<Header> register(Filter f, int page, int size) {
    return where(
            jdbc.sql(
                "SELECT "
                    + COLUMNS
                    + " FROM bills"
                    + clause(f)
                    + " ORDER BY id DESC LIMIT :n OFFSET :o"),
            f)
        .param("n", size)
        .param("o", (long) page * size)
        .query(BillStore::header)
        .list();
  }

  public long count(Filter f) {
    return where(jdbc.sql("SELECT COUNT(*) FROM bills" + clause(f)), f).query(Long.class).single();
  }

  private static String clause(Filter f) {
    StringBuilder w = new StringBuilder(" WHERE business_date BETWEEN :from AND :to");
    if (f.status() != null) {
      w.append(" AND status = :status");
    }
    if (f.q() != null) {
      w.append(
          " AND (bill_no LIKE :q OR patient_uhid LIKE :q OR patient_name LIKE :q"
              + " OR patient_mobile LIKE :q)");
    }
    return w.toString();
  }

  private static JdbcClient.StatementSpec where(JdbcClient.StatementSpec spec, Filter f) {
    spec = spec.param("from", f.from()).param("to", f.to());
    if (f.status() != null) {
      spec = spec.param("status", f.status().name());
    }
    if (f.q() != null) {
      spec = spec.param("q", "%" + f.q() + "%");
    }
    return spec;
  }

  private static Header header(ResultSet rs, int row) throws SQLException {
    String before = rs.getString("status_before");
    return new Header(
        rs.getLong("id"),
        rs.getString("bill_no"),
        BillKind.valueOf(rs.getString("kind")),
        rs.getLong("patient_id"),
        rs.getString("patient_uhid"),
        rs.getString("patient_name"),
        rs.getString("patient_gender"),
        rs.getString("patient_age"),
        rs.getString("patient_mobile"),
        rs.getString("requested_by"),
        rs.getString("outside_doctor"),
        rs.getBigDecimal("gross"),
        rs.getBigDecimal("discount"),
        rs.getString("discount_reason"),
        rs.getBigDecimal("net"),
        rs.getBigDecimal("round_off"),
        rs.getBigDecimal("payable"),
        rs.getBigDecimal("paid"),
        rs.getBigDecimal("refunded"),
        BillStatus.valueOf(rs.getString("status")),
        (Long) rs.getObject("approval_id", Long.class),
        rs.getString("cancel_reason"),
        before == null ? null : BillStatus.valueOf(before),
        rs.getObject("created_at", LocalDateTime.class),
        rs.getLong("created_by"),
        rs.getObject("business_date", LocalDate.class),
        rs.getInt("version"));
  }
}
