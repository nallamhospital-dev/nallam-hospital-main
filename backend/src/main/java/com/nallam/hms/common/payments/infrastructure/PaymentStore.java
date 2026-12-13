package com.nallam.hms.common.payments.infrastructure;

import com.nallam.hms.common.payments.api.PaymentKind;
import com.nallam.hms.common.payments.api.PaymentMode;
import com.nallam.hms.common.payments.api.PaymentSource;
import com.nallam.hms.common.payments.domain.PaymentRules.CleanPart;
import com.nallam.hms.common.shifts.api.Counter;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for the payments table; rows are written once and never changed. */
@Repository
public class PaymentStore {

  /** One stored part of a receipt. */
  public record Line(
      long id,
      String receiptNo,
      int partNo,
      PaymentKind kind,
      PaymentSource source,
      Counter counter,
      Long patientId,
      String refType,
      Long refId,
      PaymentMode mode,
      BigDecimal amount,
      BigDecimal tendered,
      BigDecimal changeGiven,
      String reference,
      LocalDateTime paidAt,
      LocalDate businessDate,
      long userId,
      Long shiftId) {}

  /** Who took a receipt and what it is for, shared by its parts. */
  public record Header(
      String receiptNo,
      PaymentKind kind,
      PaymentSource source,
      Counter counter,
      Long patientId,
      Long billId,
      Long admissionId,
      String refType,
      Long refId,
      LocalDateTime paidAt,
      LocalDate businessDate,
      long userId,
      Long shiftId) {}

  private static final String COLUMNS =
      "id, receipt_no, part_no, kind, source, counter, patient_id, ref_type, ref_id, mode, amount,"
          + " tendered, change_given, reference, paid_at, business_date, user_id, shift_id";

  private final JdbcClient jdbc;

  PaymentStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public void insert(Header h, List<CleanPart> parts) {
    int partNo = 1;
    for (CleanPart p : parts) {
      jdbc.sql(
              """
              INSERT INTO payments (receipt_no, part_no, kind, source, counter, patient_id,
                bill_id, admission_id, ref_type, ref_id, mode, amount, tendered, change_given,
                reference, paid_at, business_date, user_id, shift_id)
              VALUES (:no, :part, :kind, :source, :counter, :patient, :bill, :admission,
                :refType, :refId, :mode, :amount, :tendered, :change, :reference, :at, :day,
                :user, :shift)
              """)
          .param("no", h.receiptNo())
          .param("part", partNo++)
          .param("kind", h.kind().name())
          .param("source", h.source().name())
          .param("counter", h.counter().name())
          .param("patient", h.patientId())
          .param("bill", h.billId())
          .param("admission", h.admissionId())
          .param("refType", h.refType())
          .param("refId", h.refId())
          .param("mode", p.mode().name())
          .param("amount", p.amount())
          .param("tendered", p.tendered())
          .param("change", p.changeGiven())
          .param("reference", p.reference())
          .param("at", h.paidAt())
          .param("day", h.businessDate())
          .param("user", h.userId())
          .param("shift", h.shiftId())
          .update();
    }
  }

  public List<Line> receipt(String receiptNo) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM payments WHERE receipt_no = :no ORDER BY part_no")
        .param("no", receiptNo)
        .query(PaymentStore::line)
        .list();
  }

  /** Every payment and refund counted in one shift, oldest first (K13 §2). */
  /** Every payment and refund of one bill, oldest first: the bill's printout and refund. */
  public List<Line> forBill(long billId) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM payments WHERE bill_id = :b ORDER BY id")
        .param("b", billId)
        .query(PaymentStore::line)
        .list();
  }

  /** One row per day, counter, mode, source and cashier: the day-closing and collection views. */
  public record Total(
      java.time.LocalDate day,
      String counter,
      String mode,
      String source,
      long userId,
      BigDecimal in,
      BigDecimal out,
      long receipts) {}

  public List<Total> totals(java.time.LocalDate from, java.time.LocalDate to, Long userId) {
    return jdbc.sql(
            "SELECT business_date, counter, mode, source, user_id,"
                + " SUM(CASE WHEN kind = 'REFUND' THEN 0 ELSE amount END),"
                + " SUM(CASE WHEN kind = 'REFUND' THEN amount ELSE 0 END),"
                + " COUNT(DISTINCT receipt_no)"
                + " FROM payments WHERE business_date BETWEEN :from AND :to"
                + (userId == null ? "" : " AND user_id = :u")
                + " GROUP BY business_date, counter, mode, source, user_id"
                + " ORDER BY business_date, counter, mode")
        .param("from", from)
        .param("to", to)
        .params(userId == null ? java.util.Map.of() : java.util.Map.of("u", userId))
        .query(
            (rs, row) ->
                new Total(
                    rs.getObject(1, java.time.LocalDate.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getLong(5),
                    rs.getBigDecimal(6),
                    rs.getBigDecimal(7),
                    rs.getLong(8)))
        .list();
  }

  public List<Line> forShift(long shiftId) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM payments WHERE shift_id = :s ORDER BY id")
        .param("s", shiftId)
        .query(PaymentStore::line)
        .list();
  }

  /** Cash in the drawer of a shift right now, before the opening float. */
  public BigDecimal netCash(long shiftId) {
    return jdbc.sql(
            """
            SELECT COALESCE(SUM(CASE WHEN kind = 'REFUND' THEN -amount ELSE amount END), 0)
            FROM payments WHERE shift_id = :s AND mode = 'CASH'
            """)
        .param("s", shiftId)
        .query(BigDecimal.class)
        .single();
  }

  /** The float the shift opened with: read here so the payments box needs no shift store. */
  public BigDecimal openingFloat(long shiftId) {
    return jdbc.sql("SELECT opening_float FROM shifts WHERE id = :s")
        .param("s", shiftId)
        .query(BigDecimal.class)
        .single();
  }

  /** Payments taken with no shift (should be none, K13 §2), newest first. */
  public List<Line> outsideShifts(LocalDate from, LocalDate to) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM payments WHERE shift_id IS NULL AND business_date BETWEEN :f AND :t"
                + " ORDER BY id DESC LIMIT 500")
        .param("f", from)
        .param("t", to)
        .query(PaymentStore::line)
        .list();
  }

  /** The registration-fee receipt of a patient, if any (one in a lifetime, K04 §3). */
  public List<String> registrationReceipts(long patientId) {
    return jdbc.sql(
            "SELECT DISTINCT receipt_no FROM payments WHERE patient_id = :p AND source = 'REG'"
                + " AND kind = 'PAYMENT' ORDER BY receipt_no")
        .param("p", patientId)
        .query(String.class)
        .list();
  }

  private static Line line(ResultSet rs, int row) throws SQLException {
    return new Line(
        rs.getLong("id"),
        rs.getString("receipt_no"),
        rs.getInt("part_no"),
        PaymentKind.valueOf(rs.getString("kind")),
        PaymentSource.valueOf(rs.getString("source")),
        Counter.valueOf(rs.getString("counter")),
        (Long) rs.getObject("patient_id", Long.class),
        rs.getString("ref_type"),
        (Long) rs.getObject("ref_id", Long.class),
        PaymentMode.valueOf(rs.getString("mode")),
        rs.getBigDecimal("amount"),
        rs.getBigDecimal("tendered"),
        rs.getBigDecimal("change_given"),
        rs.getString("reference"),
        rs.getObject("paid_at", LocalDateTime.class),
        rs.getObject("business_date", LocalDate.class),
        rs.getLong("user_id"),
        (Long) rs.getObject("shift_id", Long.class));
  }
}
