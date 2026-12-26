package com.nallam.hms.pharmacy.infrastructure;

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

/** SQL for pharmacy sales, their lines, returns and the daily count. */
@Repository
public class SaleStore {

  public record Sale(
      long id,
      String billNo,
      String channel,
      Long patientId,
      String customerName,
      String customerPhone,
      Long doctorId,
      String outsideDoctor,
      Long orderId,
      String receiptNo,
      BigDecimal gross,
      BigDecimal roundOff,
      BigDecimal total,
      BigDecimal paid,
      BigDecimal refunded,
      BigDecimal refundDue,
      String status,
      String cancelReason,
      Long approvalId,
      LocalDateTime createdAt,
      long createdBy,
      LocalDate businessDate,
      int version) {}

  public record Line(
      long id,
      int lineNo,
      long itemId,
      long batchId,
      String itemName,
      String batchNo,
      LocalDate expiryDate,
      BigDecimal qty,
      BigDecimal mrp,
      BigDecimal gstPct,
      BigDecimal amount,
      BigDecimal taxable,
      BigDecimal gst,
      BigDecimal purchaseRate,
      BigDecimal returnedQty,
      Long orderItemId) {}

  public record NewSale(
      String billNo,
      String channel,
      Long patientId,
      String customerName,
      String customerPhone,
      Long doctorId,
      String outsideDoctor,
      Long orderId,
      BigDecimal gross,
      BigDecimal roundOff,
      BigDecimal total,
      LocalDateTime createdAt,
      long createdBy,
      LocalDate businessDate) {}

  public record Return(
      long id,
      String returnNo,
      long saleId,
      String status,
      String reason,
      BigDecimal amount,
      Long approvalId,
      String decisionNote,
      LocalDateTime createdAt,
      long createdBy) {}

  public record ReturnLine(
      long saleLineId, BigDecimal qty, String disposition, BigDecimal amount) {}

  public record Count(
      long id,
      LocalDate businessDate,
      String status,
      BigDecimal shortageValue,
      LocalDateTime createdAt,
      long createdBy,
      Long reviewedBy,
      String reviewNote) {}

  public record CountLine(
      long itemId,
      String itemName,
      BigDecimal expected,
      BigDecimal counted,
      BigDecimal difference,
      BigDecimal value,
      String remark) {}

  public record Filter(LocalDate from, LocalDate to, String q, String status) {}

  public record DayFigures(
      LocalDate day,
      long bills,
      BigDecimal sales,
      BigDecimal cost,
      BigDecimal registered,
      BigDecimal walkIn) {}

  public record ItemFigures(
      long itemId, String itemName, BigDecimal qty, BigDecimal sales, BigDecimal cost) {}

  private static final String COLUMNS =
      "id, bill_no, channel, patient_id, customer_name, customer_phone, doctor_id, outside_doctor,"
          + " order_id, receipt_no, gross, round_off, total, paid, refunded, refund_due, status,"
          + " cancel_reason, approval_id, created_at, created_by, business_date, version";

  private final JdbcClient jdbc;

  SaleStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long insert(NewSale s, List<Line> lines) {
    GeneratedKeyHolder keys = new GeneratedKeyHolder();
    jdbc.sql(
            "INSERT INTO pharmacy_sales (bill_no, channel, patient_id, customer_name,"
                + " customer_phone, doctor_id, outside_doctor, order_id, gross, round_off, total,"
                + " status, created_at, created_by, business_date) VALUES (:no, :ch, :p, :n, :ph,"
                + " :d, :od, :o, :g, :r, :t, 'UNPAID', :at, :by, :day)")
        .param("no", s.billNo())
        .param("ch", s.channel())
        .param("p", s.patientId())
        .param("n", s.customerName())
        .param("ph", s.customerPhone())
        .param("d", s.doctorId())
        .param("od", s.outsideDoctor())
        .param("o", s.orderId())
        .param("g", s.gross())
        .param("r", s.roundOff())
        .param("t", s.total())
        .param("at", s.createdAt())
        .param("by", s.createdBy())
        .param("day", s.businessDate())
        .update(keys, "id");
    long id = keys.getKeyAs(Number.class).longValue();
    for (Line l : lines) {
      jdbc.sql(
              "INSERT INTO pharmacy_sale_lines (sale_id, line_no, item_id, batch_id, item_name,"
                  + " batch_no, expiry_date, qty, mrp, gst_pct, amount, taxable, gst,"
                  + " purchase_rate, order_item_id) VALUES (:s, :no, :i, :b, :n, :bn, :e, :q, :m,"
                  + " :gp, :a, :tx, :g, :pr, :oi)")
          .param("s", id)
          .param("no", l.lineNo())
          .param("i", l.itemId())
          .param("b", l.batchId())
          .param("n", l.itemName())
          .param("bn", l.batchNo())
          .param("e", l.expiryDate())
          .param("q", l.qty())
          .param("m", l.mrp())
          .param("gp", l.gstPct())
          .param("a", l.amount())
          .param("tx", l.taxable())
          .param("g", l.gst())
          .param("pr", l.purchaseRate())
          .param("oi", l.orderItemId())
          .update();
    }
    return id;
  }

  public Optional<Sale> find(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM pharmacy_sales WHERE id = :id")
        .param("id", id)
        .query(SaleStore::sale)
        .optional();
  }

  public Optional<Sale> findByNo(String billNo) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM pharmacy_sales WHERE bill_no = :no")
        .param("no", billNo)
        .query(SaleStore::sale)
        .optional();
  }

  public Optional<Sale> lock(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM pharmacy_sales WHERE id = :id FOR UPDATE")
        .param("id", id)
        .query(SaleStore::sale)
        .optional();
  }

  public List<Line> lines(long saleId) {
    return jdbc.sql(
            "SELECT id, line_no, item_id, batch_id, item_name, batch_no, expiry_date, qty, mrp,"
                + " gst_pct, amount, taxable, gst, purchase_rate, returned_qty, order_item_id"
                + " FROM pharmacy_sale_lines WHERE sale_id = :s ORDER BY line_no")
        .param("s", saleId)
        .query(
            (rs, n) ->
                new Line(
                    rs.getLong("id"),
                    rs.getInt("line_no"),
                    rs.getLong("item_id"),
                    rs.getLong("batch_id"),
                    rs.getString("item_name"),
                    rs.getString("batch_no"),
                    rs.getObject("expiry_date", LocalDate.class),
                    rs.getBigDecimal("qty"),
                    rs.getBigDecimal("mrp"),
                    rs.getBigDecimal("gst_pct"),
                    rs.getBigDecimal("amount"),
                    rs.getBigDecimal("taxable"),
                    rs.getBigDecimal("gst"),
                    rs.getBigDecimal("purchase_rate"),
                    rs.getBigDecimal("returned_qty"),
                    rs.getObject("order_item_id", Long.class)))
        .list();
  }

  public boolean pay(Sale was, BigDecimal paid, String status, String receiptNo) {
    return jdbc.sql(
                "UPDATE pharmacy_sales SET paid = :p, status = :s,"
                    + " receipt_no = COALESCE(receipt_no, :r), version = version + 1"
                    + " WHERE id = :id AND version = :v")
            .param("p", paid)
            .param("s", status)
            .param("r", receiptNo)
            .param("id", was.id())
            .param("v", was.version())
            .update()
        == 1;
  }

  public boolean setState(
      Sale was, String status, String cancelReason, Long approvalId, BigDecimal refundDue) {
    return jdbc.sql(
                "UPDATE pharmacy_sales SET status = :s, cancel_reason = :c, approval_id = :a,"
                    + " refund_due = :due, version = version + 1 WHERE id = :id AND version = :v")
            .param("s", status)
            .param("c", cancelReason)
            .param("a", approvalId)
            .param("due", refundDue)
            .param("id", was.id())
            .param("v", was.version())
            .update()
        == 1;
  }

  public boolean refunded(Sale was, BigDecimal refunded, BigDecimal refundDue, String status) {
    return jdbc.sql(
                "UPDATE pharmacy_sales SET refunded = :r, refund_due = :due, status = :s,"
                    + " version = version + 1 WHERE id = :id AND version = :v")
            .param("r", refunded)
            .param("due", refundDue)
            .param("s", status)
            .param("id", was.id())
            .param("v", was.version())
            .update()
        == 1;
  }

  public void addReturned(long lineId, BigDecimal qty) {
    jdbc.sql("UPDATE pharmacy_sale_lines SET returned_qty = returned_qty + :q WHERE id = :id")
        .param("q", qty)
        .param("id", lineId)
        .update();
  }

  public List<Sale> register(Filter f, int page, int size) {
    return where(
            jdbc.sql(
                "SELECT "
                    + COLUMNS
                    + " FROM pharmacy_sales"
                    + clause(f)
                    + " ORDER BY id DESC LIMIT :size OFFSET :off"),
            f)
        .param("size", size)
        .param("off", (long) page * size)
        .query(SaleStore::sale)
        .list();
  }

  public long count(Filter f) {
    return where(jdbc.sql("SELECT COUNT(*) FROM pharmacy_sales" + clause(f)), f)
        .query(Long.class)
        .single();
  }

  public record Totals(long sales, BigDecimal billed, BigDecimal balance) {}

  /** A cancelled sale counts for nothing, and a returned medicine is taken off its bill. */
  public Totals patientTotals(long patientId) {
    return jdbc.sql(
            "SELECT COUNT(*), COALESCE(SUM(total - refunded - refund_due), 0),"
                + " COALESCE(SUM(CASE WHEN status IN ('UNPAID', 'PARTIALLY_PAID') THEN total - paid ELSE 0 END), 0)"
                + " FROM pharmacy_sales WHERE patient_id = :p AND status <> 'CANCELLED'"
                + " AND NOT (status = 'REFUND_DUE' AND cancel_reason IS NOT NULL)")
        .param("p", patientId)
        .query((rs, n) -> new Totals(rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3)))
        .single();
  }

  public List<Sale> ofPatient(long patientId, int limit) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM pharmacy_sales WHERE patient_id = :p ORDER BY id DESC LIMIT :n")
        .param("p", patientId)
        .param("n", limit)
        .query(SaleStore::sale)
        .list();
  }

  public List<Sale> refundsDue() {
    return jdbc.sql(
            "SELECT " + COLUMNS + " FROM pharmacy_sales WHERE status = 'REFUND_DUE' ORDER BY id")
        .query(SaleStore::sale)
        .list();
  }

  private static String clause(Filter f) {
    StringBuilder s = new StringBuilder(" WHERE business_date BETWEEN :from AND :to");
    if (f.status() != null) {
      s.append(" AND status = :status");
    }
    if (f.q() != null) {
      s.append(
          " AND (bill_no LIKE :q OR customer_name LIKE :q OR customer_phone LIKE :q"
              + " OR patient_id IN (SELECT id FROM patients WHERE full_name LIKE :q"
              + " OR uhid LIKE :q OR mobile LIKE :q))");
    }
    return s.toString();
  }

  private static JdbcClient.StatementSpec where(JdbcClient.StatementSpec spec, Filter f) {
    spec = spec.param("from", f.from()).param("to", f.to());
    if (f.status() != null) {
      spec = spec.param("status", f.status());
    }
    if (f.q() != null) {
      spec = spec.param("q", "%" + f.q() + "%");
    }
    return spec;
  }

  // ---- Returns --------------------------------------------------------------------------------

  public long insertReturn(
      String returnNo,
      long saleId,
      String reason,
      BigDecimal amount,
      LocalDateTime at,
      long by,
      List<ReturnLine> lines) {
    GeneratedKeyHolder keys = new GeneratedKeyHolder();
    jdbc.sql(
            "INSERT INTO pharmacy_returns (return_no, sale_id, status, reason, amount, created_at,"
                + " created_by) VALUES (:no, :s, 'PENDING', :r, :a, :at, :by)")
        .param("no", returnNo)
        .param("s", saleId)
        .param("r", reason)
        .param("a", amount)
        .param("at", at)
        .param("by", by)
        .update(keys, "id");
    long id = keys.getKeyAs(Number.class).longValue();
    for (ReturnLine l : lines) {
      jdbc.sql(
              "INSERT INTO pharmacy_return_lines (return_id, sale_line_id, qty, disposition, amount)"
                  + " VALUES (:r, :l, :q, :d, :a)")
          .param("r", id)
          .param("l", l.saleLineId())
          .param("q", l.qty())
          .param("d", l.disposition())
          .param("a", l.amount())
          .update();
    }
    return id;
  }

  public void setReturnApproval(long id, long approvalId) {
    jdbc.sql("UPDATE pharmacy_returns SET approval_id = :a WHERE id = :id")
        .param("a", approvalId)
        .param("id", id)
        .update();
  }

  public Optional<Return> lockReturn(long id) {
    return jdbc.sql(
            "SELECT id, return_no, sale_id, status, reason, amount, approval_id, decision_note,"
                + " created_at, created_by FROM pharmacy_returns WHERE id = :id FOR UPDATE")
        .param("id", id)
        .query(SaleStore::ret)
        .optional();
  }

  public List<Return> returnsOf(long saleId) {
    return jdbc.sql(
            "SELECT id, return_no, sale_id, status, reason, amount, approval_id, decision_note,"
                + " created_at, created_by FROM pharmacy_returns WHERE sale_id = :s ORDER BY id")
        .param("s", saleId)
        .query(SaleStore::ret)
        .list();
  }

  public List<ReturnLine> returnLines(long returnId) {
    return jdbc.sql(
            "SELECT sale_line_id, qty, disposition, amount FROM pharmacy_return_lines"
                + " WHERE return_id = :r")
        .param("r", returnId)
        .query(
            (rs, n) ->
                new ReturnLine(
                    rs.getLong("sale_line_id"),
                    rs.getBigDecimal("qty"),
                    rs.getString("disposition"),
                    rs.getBigDecimal("amount")))
        .list();
  }

  /** Units of each sale line already waiting in a pending return. */
  public java.util.Map<Long, BigDecimal> pendingReturnQty(long saleId) {
    java.util.Map<Long, BigDecimal> out = new java.util.HashMap<>();
    jdbc.sql(
            "SELECT l.sale_line_id, SUM(l.qty) q FROM pharmacy_return_lines l"
                + " JOIN pharmacy_returns r ON r.id = l.return_id"
                + " WHERE r.sale_id = :s AND r.status = 'PENDING' GROUP BY l.sale_line_id")
        .param("s", saleId)
        .query(
            (rs, n) -> {
              out.put(rs.getLong("sale_line_id"), rs.getBigDecimal("q"));
              return null;
            })
        .list();
    return out;
  }

  public boolean decideReturn(long id, String status, long by, LocalDateTime at, String note) {
    return jdbc.sql(
                "UPDATE pharmacy_returns SET status = :s, decided_by = :by, decided_at = :at,"
                    + " decision_note = :n WHERE id = :id AND status = 'PENDING'")
            .param("s", status)
            .param("by", by)
            .param("at", at)
            .param("n", note)
            .param("id", id)
            .update()
        == 1;
  }

  // ---- Count ----------------------------------------------------------------------------------

  public Optional<Count> count(LocalDate day) {
    return jdbc.sql(
            "SELECT id, business_date, status, shortage_value, created_at, created_by,"
                + " reviewed_by, review_note FROM pharmacy_counts WHERE business_date = :d")
        .param("d", day)
        .query(SaleStore::countRow)
        .optional();
  }

  public Optional<Count> lockCount(long id) {
    return jdbc.sql(
            "SELECT id, business_date, status, shortage_value, created_at, created_by,"
                + " reviewed_by, review_note FROM pharmacy_counts WHERE id = :id FOR UPDATE")
        .param("id", id)
        .query(SaleStore::countRow)
        .optional();
  }

  public List<Count> countsWaiting() {
    return jdbc.sql(
            "SELECT id, business_date, status, shortage_value, created_at, created_by,"
                + " reviewed_by, review_note FROM pharmacy_counts WHERE status = 'SUBMITTED'"
                + " ORDER BY business_date DESC")
        .query(SaleStore::countRow)
        .list();
  }

  public long insertCount(
      LocalDate day,
      String status,
      BigDecimal shortage,
      LocalDateTime at,
      long by,
      List<CountLine> lines) {
    GeneratedKeyHolder keys = new GeneratedKeyHolder();
    jdbc.sql(
            "INSERT INTO pharmacy_counts (business_date, status, shortage_value, created_at,"
                + " created_by) VALUES (:d, :s, :v, :at, :by)")
        .param("d", day)
        .param("s", status)
        .param("v", shortage)
        .param("at", at)
        .param("by", by)
        .update(keys, "id");
    long id = keys.getKeyAs(Number.class).longValue();
    for (CountLine l : lines) {
      jdbc.sql(
              "INSERT INTO pharmacy_count_lines (count_id, item_id, item_name, expected, counted,"
                  + " difference, value, remark) VALUES (:c, :i, :n, :e, :k, :d, :v, :r)")
          .param("c", id)
          .param("i", l.itemId())
          .param("n", l.itemName())
          .param("e", l.expected())
          .param("k", l.counted())
          .param("d", l.difference())
          .param("v", l.value())
          .param("r", l.remark())
          .update();
    }
    return id;
  }

  public List<CountLine> countLines(long countId) {
    return jdbc.sql(
            "SELECT item_id, item_name, expected, counted, difference, value, remark"
                + " FROM pharmacy_count_lines WHERE count_id = :c ORDER BY id")
        .param("c", countId)
        .query(
            (rs, n) ->
                new CountLine(
                    rs.getLong("item_id"),
                    rs.getString("item_name"),
                    rs.getBigDecimal("expected"),
                    rs.getBigDecimal("counted"),
                    rs.getBigDecimal("difference"),
                    rs.getBigDecimal("value"),
                    rs.getString("remark")))
        .list();
  }

  public boolean review(long id, long by, LocalDateTime at, String note) {
    return jdbc.sql(
                "UPDATE pharmacy_counts SET status = 'REVIEWED', reviewed_by = :by,"
                    + " reviewed_at = :at, review_note = :n WHERE id = :id AND status = 'SUBMITTED'")
            .param("by", by)
            .param("at", at)
            .param("n", note)
            .param("id", id)
            .update()
        == 1;
  }

  // ---- Insights -------------------------------------------------------------------------------

  /** Net of returned units; cancelled bills left out. */
  public List<DayFigures> days(LocalDate from, LocalDate to) {
    return jdbc.sql(
            "SELECT s.business_date d, COUNT(DISTINCT s.id) bills,"
                + " SUM(l.amount * (l.qty - l.returned_qty) / l.qty) sales,"
                + " SUM(COALESCE(l.purchase_rate, 0) * (l.qty - l.returned_qty)) cost,"
                + " SUM(CASE WHEN s.patient_id IS NULL THEN 0"
                + "   ELSE l.amount * (l.qty - l.returned_qty) / l.qty END) registered,"
                + " SUM(CASE WHEN s.patient_id IS NULL"
                + "   THEN l.amount * (l.qty - l.returned_qty) / l.qty ELSE 0 END) walkin"
                + " FROM pharmacy_sales s JOIN pharmacy_sale_lines l ON l.sale_id = s.id"
                + " WHERE s.business_date BETWEEN :f AND :t"
                + " AND s.status NOT IN ('CANCELLED', 'CANCEL_PENDING')"
                + " GROUP BY s.business_date ORDER BY s.business_date")
        .param("f", from)
        .param("t", to)
        .query(
            (rs, n) ->
                new DayFigures(
                    rs.getObject("d", LocalDate.class),
                    rs.getLong("bills"),
                    money(rs.getBigDecimal("sales")),
                    money(rs.getBigDecimal("cost")),
                    money(rs.getBigDecimal("registered")),
                    money(rs.getBigDecimal("walkin"))))
        .list();
  }

  public List<ItemFigures> topItems(LocalDate from, LocalDate to, int limit) {
    return jdbc.sql(
            "SELECT l.item_id, MAX(l.item_name) n, SUM(l.qty - l.returned_qty) q,"
                + " SUM(l.amount * (l.qty - l.returned_qty) / l.qty) sales,"
                + " SUM(COALESCE(l.purchase_rate, 0) * (l.qty - l.returned_qty)) cost"
                + " FROM pharmacy_sales s JOIN pharmacy_sale_lines l ON l.sale_id = s.id"
                + " WHERE s.business_date BETWEEN :f AND :t"
                + " AND s.status NOT IN ('CANCELLED', 'CANCEL_PENDING')"
                + " GROUP BY l.item_id ORDER BY sales DESC LIMIT :n")
        .param("f", from)
        .param("t", to)
        .param("n", limit)
        .query(
            (rs, n) ->
                new ItemFigures(
                    rs.getLong("item_id"),
                    rs.getString("n"),
                    rs.getBigDecimal("q"),
                    money(rs.getBigDecimal("sales")),
                    money(rs.getBigDecimal("cost"))))
        .list();
  }

  private static BigDecimal money(BigDecimal v) {
    return v == null ? BigDecimal.ZERO.setScale(2) : v.setScale(2, java.math.RoundingMode.HALF_UP);
  }

  private static LocalDateTime time(ResultSet rs, String col) throws SQLException {
    Timestamp t = rs.getTimestamp(col);
    return t == null ? null : t.toLocalDateTime();
  }

  private static Sale sale(ResultSet rs, int row) throws SQLException {
    return new Sale(
        rs.getLong("id"),
        rs.getString("bill_no"),
        rs.getString("channel"),
        rs.getObject("patient_id", Long.class),
        rs.getString("customer_name"),
        rs.getString("customer_phone"),
        rs.getObject("doctor_id", Long.class),
        rs.getString("outside_doctor"),
        rs.getObject("order_id", Long.class),
        rs.getString("receipt_no"),
        rs.getBigDecimal("gross"),
        rs.getBigDecimal("round_off"),
        rs.getBigDecimal("total"),
        rs.getBigDecimal("paid"),
        rs.getBigDecimal("refunded"),
        rs.getBigDecimal("refund_due"),
        rs.getString("status"),
        rs.getString("cancel_reason"),
        rs.getObject("approval_id", Long.class),
        time(rs, "created_at"),
        rs.getLong("created_by"),
        rs.getObject("business_date", LocalDate.class),
        rs.getInt("version"));
  }

  private static Return ret(ResultSet rs, int row) throws SQLException {
    return new Return(
        rs.getLong("id"),
        rs.getString("return_no"),
        rs.getLong("sale_id"),
        rs.getString("status"),
        rs.getString("reason"),
        rs.getBigDecimal("amount"),
        rs.getObject("approval_id", Long.class),
        rs.getString("decision_note"),
        time(rs, "created_at"),
        rs.getLong("created_by"));
  }

  private static Count countRow(ResultSet rs, int row) throws SQLException {
    return new Count(
        rs.getLong("id"),
        rs.getObject("business_date", LocalDate.class),
        rs.getString("status"),
        rs.getBigDecimal("shortage_value"),
        time(rs, "created_at"),
        rs.getLong("created_by"),
        rs.getObject("reviewed_by", Long.class),
        rs.getString("review_note"));
  }
}
