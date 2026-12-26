package com.nallam.hms.store.infrastructure;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for grns and grn_lines; the only class that touches them. */
@Repository
public class GrnStore {

  public record Header(
      long id,
      String grnNo,
      long supplierId,
      String invoiceNo,
      LocalDate invoiceDate,
      long locationId,
      String docsNote,
      BigDecimal subtotal,
      BigDecimal tax,
      BigDecimal total,
      BigDecimal billTotal,
      BigDecimal billDiff,
      String exceptions,
      String status,
      Long approvalId,
      LocalDateTime createdAt,
      long createdBy,
      LocalDateTime postedAt,
      int version) {}

  public record Line(
      int lineNo,
      long itemId,
      String batchNo,
      LocalDate mfgDate,
      LocalDate expiryDate,
      BigDecimal invoiceQty,
      BigDecimal receivedQty,
      BigDecimal rate,
      BigDecimal mrp,
      BigDecimal gstPct,
      BigDecimal amount,
      Long batchId) {}

  /** A free line (rate 0) is a gift, not a price to compare the next bill with. */
  public record LastPrice(long itemId, BigDecimal rate, LocalDate invoiceDate, long supplierId) {}

  private static final String COLUMNS =
      "id, grn_no, supplier_id, invoice_no, invoice_date, location_id, docs_note, subtotal, tax,"
          + " total, bill_total, bill_diff, exceptions, status, approval_id, created_at, created_by, posted_at, version";

  private final JdbcClient jdbc;

  GrnStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** The key is emptied when a bill is rejected, so a rejected bill can be entered again. */
  public boolean received(long supplierId, String invoiceNo) {
    return jdbc.sql("SELECT COUNT(*) FROM grns WHERE supplier_id = :s AND invoice_key = :i")
            .param("s", supplierId)
            .param("i", invoiceNo)
            .query(Long.class)
            .single()
        > 0;
  }

  /** Empty when the same supplier's invoice number is already in. */
  public Optional<Long> insert(Header h, LocalDate day, List<Line> lines) {
    KeyHolder key = new GeneratedKeyHolder();
    try {
      jdbc.sql(
              """
              INSERT INTO grns (grn_no, supplier_id, invoice_no, invoice_key, invoice_date,
                location_id, docs_note, subtotal, tax, total, bill_total, bill_diff, exceptions,
                status, created_at, created_by, posted_at, business_date)
              VALUES (:no, :supplier, :invoice, :invoice, :invoiceDate, :place, :docs, :subtotal,
                :tax, :total, :billTotal, :billDiff, :exceptions, :status, :at, :by, :posted, :day)
              """)
          .param("no", h.grnNo())
          .param("supplier", h.supplierId())
          .param("invoice", h.invoiceNo())
          .param("invoiceDate", h.invoiceDate())
          .param("place", h.locationId())
          .param("docs", h.docsNote())
          .param("subtotal", h.subtotal())
          .param("tax", h.tax())
          .param("total", h.total())
          .param("billTotal", h.billTotal())
          .param("billDiff", h.billDiff())
          .param("exceptions", h.exceptions())
          .param("status", h.status())
          .param("at", h.createdAt())
          .param("by", h.createdBy())
          .param("posted", h.postedAt())
          .param("day", day)
          .update(key, "id");
    } catch (DuplicateKeyException e) {
      return Optional.empty();
    }
    long id = key.getKeyAs(Number.class).longValue();
    for (Line l : lines) {
      jdbc.sql(
              """
              INSERT INTO grn_lines (grn_id, line_no, item_id, batch_no, mfg_date, expiry_date,
                invoice_qty, received_qty, rate, mrp, gst_pct, amount)
              VALUES (:grn, :no, :item, :batch, :mfg, :exp, :iq, :rq, :rate, :mrp, :gst, :amount)
              """)
          .param("grn", id)
          .param("no", l.lineNo())
          .param("item", l.itemId())
          .param("batch", l.batchNo())
          .param("mfg", l.mfgDate())
          .param("exp", l.expiryDate())
          .param("iq", l.invoiceQty())
          .param("rq", l.receivedQty())
          .param("rate", l.rate())
          .param("mrp", l.mrp())
          .param("gst", l.gstPct())
          .param("amount", l.amount())
          .update();
    }
    return Optional.of(id);
  }

  public Optional<Header> find(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM grns WHERE id = :id")
        .param("id", id)
        .query(GrnStore::header)
        .optional();
  }

  public Optional<Header> lock(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM grns WHERE id = :id FOR UPDATE")
        .param("id", id)
        .query(GrnStore::header)
        .optional();
  }

  public List<Line> lines(long grnId) {
    return jdbc.sql(
            "SELECT line_no, item_id, batch_no, mfg_date, expiry_date, invoice_qty, received_qty,"
                + " rate, mrp, gst_pct, amount, batch_id FROM grn_lines WHERE grn_id = :g ORDER BY line_no")
        .param("g", grnId)
        .query(
            (rs, row) ->
                new Line(
                    rs.getInt(1),
                    rs.getLong(2),
                    rs.getString(3),
                    rs.getObject(4, LocalDate.class),
                    rs.getObject(5, LocalDate.class),
                    rs.getBigDecimal(6),
                    rs.getBigDecimal(7),
                    rs.getBigDecimal(8),
                    rs.getBigDecimal(9),
                    rs.getBigDecimal(10),
                    rs.getBigDecimal(11),
                    (Long) rs.getObject(12, Long.class)))
        .list();
  }

  /** What each item cost on the newest posted bill, whoever supplied it. */
  public List<LastPrice> lastPrices(Collection<Long> itemIds) {
    if (itemIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            SELECT item_id, rate, invoice_date, supplier_id FROM (
              SELECT l.item_id, l.rate, g.invoice_date, g.supplier_id,
                ROW_NUMBER() OVER (PARTITION BY l.item_id
                  ORDER BY g.posted_at DESC, g.id DESC, l.line_no DESC) AS newest
              FROM grn_lines l JOIN grns g ON g.id = l.grn_id
              WHERE g.status = 'POSTED' AND l.rate > 0 AND l.item_id IN (:ids)) p
            WHERE newest = 1
            """)
        .param("ids", itemIds)
        .query(
            (rs, row) ->
                new LastPrice(
                    rs.getLong(1),
                    rs.getBigDecimal(2),
                    rs.getObject(3, LocalDate.class),
                    rs.getLong(4)))
        .list();
  }

  public void setLineBatch(long grnId, int lineNo, long batchId) {
    jdbc.sql("UPDATE grn_lines SET batch_id = :b WHERE grn_id = :g AND line_no = :n")
        .param("b", batchId)
        .param("g", grnId)
        .param("n", lineNo)
        .update();
  }

  public void setApproval(long id, long approvalId) {
    jdbc.sql("UPDATE grns SET approval_id = :a WHERE id = :id")
        .param("a", approvalId)
        .param("id", id)
        .update();
  }

  public boolean markPosted(Header h, LocalDateTime at) {
    return jdbc.sql(
                "UPDATE grns SET status = 'POSTED', posted_at = :at, version = version + 1"
                    + " WHERE id = :id AND version = :v AND status <> 'POSTED'")
            .param("at", at)
            .param("id", h.id())
            .param("v", h.version())
            .update()
        == 1;
  }

  /** A rejected bill frees its invoice number, so it can be entered again correctly. */
  public boolean markRejected(Header h) {
    return jdbc.sql(
                "UPDATE grns SET status = 'REJECTED', invoice_key = NULL, version = version + 1"
                    + " WHERE id = :id AND version = :v AND status = 'PENDING_APPROVAL'")
            .param("id", h.id())
            .param("v", h.version())
            .update()
        == 1;
  }

  public int countWaiting(long locationId) {
    return jdbc.sql(
            "SELECT COUNT(*) FROM grns WHERE location_id = :l AND status = 'PENDING_APPROVAL'")
        .param("l", locationId)
        .query(Integer.class)
        .single();
  }

  public List<Header> list(LocalDate from, LocalDate to, String status) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM grns WHERE business_date BETWEEN :from AND :to"
                + (status == null ? "" : " AND status = :status")
                + " ORDER BY id DESC LIMIT 500")
        .param("from", from)
        .param("to", to)
        .params(status == null ? java.util.Map.of() : java.util.Map.of("status", status))
        .query(GrnStore::header)
        .list();
  }

  private static Header header(ResultSet rs, int row) throws SQLException {
    return new Header(
        rs.getLong("id"),
        rs.getString("grn_no"),
        rs.getLong("supplier_id"),
        rs.getString("invoice_no"),
        rs.getObject("invoice_date", LocalDate.class),
        rs.getLong("location_id"),
        rs.getString("docs_note"),
        rs.getBigDecimal("subtotal"),
        rs.getBigDecimal("tax"),
        rs.getBigDecimal("total"),
        rs.getBigDecimal("bill_total"),
        rs.getBigDecimal("bill_diff"),
        rs.getString("exceptions"),
        rs.getString("status"),
        (Long) rs.getObject("approval_id", Long.class),
        rs.getObject("created_at", LocalDateTime.class),
        rs.getLong("created_by"),
        rs.getObject("posted_at", LocalDateTime.class),
        rs.getInt("version"));
  }
}
