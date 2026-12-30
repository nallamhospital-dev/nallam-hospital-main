package com.nallam.hms.common.lab.infrastructure;

import com.nallam.hms.common.lab.domain.LabResultRules.Applied;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Receive, reject and result rows (docs/modules/07-lab-part2.md slice L2b). */
@Repository
public class LabResultStore {

  public record TubeRef(
      long sampleId,
      long visitId,
      String code,
      LocalDateTime collectedAt,
      LocalDateTime receivedAt,
      int rejectedCount,
      String lastRejectReason) {}

  /** One test of a visit and the tube it is drawn into. */
  public record TestRow(
      long orderItemId,
      long tariffId,
      long sampleId,
      String tubeCode,
      LocalDateTime collectedAt,
      LocalDateTime receivedAt,
      String itemStatus) {}

  public record ResultSet(
      long orderItemId,
      List<Applied> format,
      long enteredBy,
      LocalDateTime enteredAt,
      boolean critical,
      LocalDateTime criticalSince,
      int version,
      LocalDateTime verifiedAt,
      String reportNo,
      String signerName,
      String signerQualification,
      String signerRegNo,
      Long signatureFileId,
      Head head,
      int printCount,
      int amendmentNo,
      LocalDateTime amendedAt) {}

  /** The test as it was named and described when the report was signed. */
  public record Head(
      String code, String name, String department, String sampleType, String method, String note) {}

  public record Call(
      long orderItemId,
      String toName,
      String toRole,
      String phone,
      String outcome,
      boolean readBack,
      String note,
      String criticalValues,
      long by,
      LocalDateTime at) {}

  public record Signature(
      long by, String name, String qualification, String regNo, Long signatureFileId) {}

  /** A critical value nobody has reported to the doctor in time. */
  public record Overdue(long orderItemId, long visitId, String sid, LocalDateTime since) {}

  public record Value(int sortOrder, String name, String value, String flag) {}

  public record Change(
      String name, String oldValue, String newValue, String reason, long by, LocalDateTime at) {}

  public record VisitFacts(long id, String sid, long patientId, Boolean pregnant, boolean open) {}

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final JdbcClient jdbc;

  LabResultStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<TubeRef> tube(String code) {
    return jdbc.sql(
            """
            SELECT id, lab_visit_id, tube_code, collected_at, received_at, rejected_count,
              last_reject_reason
            FROM lab_samples WHERE tube_code = :c
            """)
        .param("c", code)
        .query(
            (rs, n) ->
                new TubeRef(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getString(3),
                    rs.getObject(4, LocalDateTime.class),
                    rs.getObject(5, LocalDateTime.class),
                    rs.getInt(6),
                    rs.getString(7)))
        .optional();
  }

  public Optional<VisitFacts> visit(long visitId) {
    return jdbc.sql("SELECT id, sid, patient_id, pregnant, status FROM lab_visits WHERE id = :id")
        .param("id", visitId)
        .query(
            (rs, n) ->
                new VisitFacts(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getLong(3),
                    rs.getObject(4, Boolean.class),
                    "OPEN".equals(rs.getString(5))))
        .optional();
  }

  /**
   * Holds the bill, then the visit, so saving results, rejecting a tube and cancelling the bill
   * come one after the other. Gives the bill's latest status; null when there is no bill.
   */
  public String lockForWork(long visitId) {
    Long bill =
        jdbc
            .sql("SELECT bill_id FROM lab_visits WHERE id = :id")
            .param("id", visitId)
            .query((rs, n) -> rs.getObject(1, Long.class))
            .list()
            .stream()
            .filter(java.util.Objects::nonNull)
            .findFirst()
            .orElse(null);
    String status =
        bill == null
            ? null
            : jdbc.sql("SELECT status FROM bills WHERE id = :b FOR SHARE")
                .param("b", bill)
                .query(String.class)
                .single();
    jdbc.sql("SELECT id FROM lab_visits WHERE id = :id FOR UPDATE")
        .param("id", visitId)
        .query(Long.class)
        .optional();
    return status;
  }

  /** The tube as it is now, not as this transaction first saw it. */
  public boolean receivedNow(long sampleId) {
    return jdbc.sql("SELECT received_at FROM lab_samples WHERE id = :s FOR UPDATE")
        .param("s", sampleId)
        .query((rs, n) -> rs.getObject(1, LocalDateTime.class) != null)
        .single();
  }

  /** Latest rows: a test verified a moment ago is seen. */
  public boolean anyReleased(long sampleId) {
    return !jdbc.sql(
            """
            SELECT order_item_id FROM lab_result_sets
            WHERE sample_id = :s AND verified_at IS NOT NULL FOR SHARE
            """)
        .param("s", sampleId)
        .query(Long.class)
        .list()
        .isEmpty();
  }

  public boolean anyToVerify(long visitId) {
    return jdbc.sql(
                "SELECT COUNT(*) FROM lab_result_sets WHERE lab_visit_id = :v AND verified_at IS NULL")
            .param("v", visitId)
            .query(Long.class)
            .single()
        > 0;
  }

  public Optional<Long> visitOfItem(long orderItemId) {
    return jdbc.sql(
            """
            SELECT s.lab_visit_id FROM lab_sample_orders so JOIN lab_samples s ON s.id = so.sample_id
            WHERE so.order_item_id = :i
            """)
        .param("i", orderItemId)
        .query(Long.class)
        .optional();
  }

  /** False when the tube is already received (a second scan changes nothing). */
  public boolean receive(long sampleId, LocalDateTime at, long by) {
    return jdbc.sql(
                """
                UPDATE lab_samples SET received_at = :at, received_by = :by, version = version + 1
                WHERE id = :id AND collected_at IS NOT NULL AND received_at IS NULL
                """)
            .param("at", at)
            .param("by", by)
            .param("id", sampleId)
            .update()
        == 1;
  }

  /**
   * LR-13: the tube is drawn again; its results are cleared (corrections already logged stay in the
   * history) and the counter token waits again.
   */
  public void reject(long sampleId, long visitId, String reason, LocalDateTime at, long by) {
    jdbc.sql("DELETE FROM lab_result_sets WHERE sample_id = :s").param("s", sampleId).update();
    jdbc.sql(
            """
            UPDATE lab_samples SET collected_at = NULL, collected_by = NULL, received_at = NULL,
              received_by = NULL, rejected_count = rejected_count + 1, last_reject_reason = :reason,
              last_rejected_at = :at, last_rejected_by = :by, version = version + 1
            WHERE id = :s
            """)
        .param("reason", reason)
        .param("at", at)
        .param("by", by)
        .param("s", sampleId)
        .update();
    jdbc.sql(
            """
            UPDATE lab_visits SET token_status = 'WAITING', version = version + 1
            WHERE id = :v AND token_status = 'DONE'
            """)
        .param("v", visitId)
        .update();
  }

  public List<TestRow> tests(long visitId) {
    return jdbc.sql(
            """
            SELECT i.id, i.tariff_id, s.id, s.tube_code, s.collected_at, s.received_at, i.status
            FROM lab_samples s JOIN lab_sample_orders so ON so.sample_id = s.id
              JOIN order_items i ON i.id = so.order_item_id
            WHERE s.lab_visit_id = :v ORDER BY s.id, i.id
            """)
        .param("v", visitId)
        .query(
            (rs, n) ->
                new TestRow(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getLong(3),
                    rs.getString(4),
                    rs.getObject(5, LocalDateTime.class),
                    rs.getObject(6, LocalDateTime.class),
                    rs.getString(7)))
        .list();
  }

  public Map<Long, ResultSet> sets(Collection<Long> itemIds) {
    if (itemIds.isEmpty()) {
      return Map.of();
    }
    return jdbc
        .sql(
            """
            SELECT order_item_id, format, entered_by, entered_at, critical, critical_since, version,
              verified_at, report_no, signer_name, signer_qualification, signer_reg_no,
              signature_file_id, report_head, print_count, amendment_no, amended_at
            FROM lab_result_sets WHERE order_item_id IN (:ids)
            """)
        .param("ids", itemIds)
        .query(
            (rs, n) ->
                new ResultSet(
                    rs.getLong(1),
                    Arrays.asList(JSON.readValue(rs.getString(2), Applied[].class)),
                    rs.getLong(3),
                    rs.getObject(4, LocalDateTime.class),
                    rs.getBoolean(5),
                    rs.getObject(6, LocalDateTime.class),
                    rs.getInt(7),
                    rs.getObject(8, LocalDateTime.class),
                    rs.getString(9),
                    rs.getString(10),
                    rs.getString(11),
                    rs.getString(12),
                    rs.getObject(13, Long.class),
                    rs.getString(14) == null ? null : JSON.readValue(rs.getString(14), Head.class),
                    rs.getInt(15),
                    rs.getInt(16),
                    rs.getObject(17, LocalDateTime.class)))
        .list()
        .stream()
        .collect(Collectors.toMap(ResultSet::orderItemId, s -> s));
  }

  public Map<Long, List<Value>> values(Collection<Long> itemIds) {
    if (itemIds.isEmpty()) {
      return Map.of();
    }
    Map<Long, List<Value>> out = new HashMap<>();
    jdbc.sql(
            """
            SELECT order_item_id, sort_order, name, value_text, flag FROM lab_results
            WHERE order_item_id IN (:ids) ORDER BY order_item_id, sort_order
            """)
        .param("ids", itemIds)
        .query(
            rs -> {
              out.computeIfAbsent(rs.getLong(1), k -> new java.util.ArrayList<>())
                  .add(new Value(rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5)));
            });
    return out;
  }

  public Map<Long, List<Change>> history(Collection<Long> itemIds) {
    if (itemIds.isEmpty()) {
      return Map.of();
    }
    Map<Long, List<Change>> out = new HashMap<>();
    jdbc.sql(
            """
            SELECT order_item_id, name, old_value, new_value, reason, changed_by, changed_at
            FROM lab_result_history WHERE order_item_id IN (:ids) ORDER BY id
            """)
        .param("ids", itemIds)
        .query(
            rs -> {
              out.computeIfAbsent(rs.getLong(1), k -> new java.util.ArrayList<>())
                  .add(
                      new Change(
                          rs.getString(2),
                          rs.getString(3),
                          rs.getString(4),
                          rs.getString(5),
                          rs.getLong(6),
                          rs.getObject(7, LocalDateTime.class)));
            });
    return out;
  }

  /** The latest earlier verified results of the same test for the same patient (the delta view). */
  public Optional<Long> previous(long patientId, long tariffId, long exceptItemId) {
    return jdbc.sql(
            """
            SELECT r.order_item_id FROM lab_result_sets r
              JOIN order_items i ON i.id = r.order_item_id
              JOIN lab_visits v ON v.id = r.lab_visit_id
            WHERE v.patient_id = :p AND i.tariff_id = :t AND r.order_item_id <> :x
              AND r.verified_at IS NOT NULL
            ORDER BY r.verified_at DESC LIMIT 1
            """)
        .param("p", patientId)
        .param("t", tariffId)
        .param("x", exceptItemId)
        .query(Long.class)
        .optional();
  }

  /** False when someone else saved the first results of this test a moment ago. */
  public boolean insertSet(
      long itemId,
      long visitId,
      long sampleId,
      List<Applied> format,
      LocalDateTime at,
      long by,
      boolean critical) {
    try {
      jdbc.sql(
              """
            INSERT INTO lab_result_sets (order_item_id, lab_visit_id, sample_id, format, entered_by,
              entered_at, critical, critical_since)
            VALUES (:i, :v, :s, :f, :by, :at, :c, :since)
            """)
          .param("i", itemId)
          .param("v", visitId)
          .param("s", sampleId)
          .param("f", JSON.writeValueAsString(format))
          .param("by", by)
          .param("at", at)
          .param("c", critical)
          .param("since", critical ? at : null)
          .update();
      return true;
    } catch (DuplicateKeyException e) {
      return false;
    }
  }

  /** False when someone saved this test since {@code version} was read. */
  public boolean updateSet(
      long itemId, int version, boolean critical, LocalDateTime criticalSince) {
    return jdbc.sql(
                """
                UPDATE lab_result_sets SET critical = :c, critical_since = :since,
                  version = version + 1
                WHERE order_item_id = :i AND version = :version AND verified_at IS NULL
                """)
            .param("c", critical)
            .param("since", criticalSince)
            .param("i", itemId)
            .param("version", version)
            .update()
        == 1;
  }

  public void replaceValues(long itemId, List<Value> values, Map<String, BigDecimal> numbers) {
    jdbc.sql("DELETE FROM lab_results WHERE order_item_id = :i").param("i", itemId).update();
    for (Value v : values) {
      jdbc.sql(
              """
              INSERT INTO lab_results (order_item_id, sort_order, name, value_text, value_num, flag)
              VALUES (:i, :o, :n, :t, :num, :f)
              """)
          .param("i", itemId)
          .param("o", v.sortOrder())
          .param("n", v.name())
          .param("t", v.value())
          .param("num", numbers.get(v.name()))
          .param("f", v.flag())
          .update();
    }
  }

  /** False when the results changed since {@code version} was read, or are already released. */
  public boolean verify(
      long itemId, int version, String reportNo, Signature s, Head head, LocalDateTime at) {
    return jdbc.sql(
                """
                UPDATE lab_result_sets SET verified_by = :by, verified_at = :at, report_no = :no,
                  signer_name = :name, signer_qualification = :q, signer_reg_no = :reg,
                  signature_file_id = :file, report_head = :head, version = version + 1
                WHERE order_item_id = :i AND version = :version AND verified_at IS NULL
                """)
            .param("by", s.by())
            .param("at", at)
            .param("no", reportNo)
            .param("name", s.name())
            .param("q", s.qualification())
            .param("reg", s.regNo())
            .param("file", s.signatureFileId())
            .param("head", JSON.writeValueAsString(head))
            .param("i", itemId)
            .param("version", version)
            .update()
        == 1;
  }

  public void addCall(Call c) {
    jdbc.sql(
            """
            INSERT INTO lab_critical_calls (order_item_id, to_name, to_role, phone, outcome,
              read_back, note, critical_values, called_by, called_at)
            VALUES (:i, :name, :role, :phone, :outcome, :back, :note, :vals, :by, :at)
            """)
        .param("i", c.orderItemId())
        .param("name", c.toName())
        .param("role", c.toRole())
        .param("phone", c.phone())
        .param("outcome", c.outcome())
        .param("back", c.readBack())
        .param("note", c.note())
        .param("vals", c.criticalValues())
        .param("by", c.by())
        .param("at", c.at())
        .update();
  }

  public Map<Long, List<Call>> calls(Collection<Long> itemIds) {
    if (itemIds.isEmpty()) {
      return Map.of();
    }
    return jdbc
        .sql(
            """
            SELECT order_item_id, to_name, to_role, phone, outcome, read_back, note,
              critical_values, called_by, called_at
            FROM lab_critical_calls WHERE order_item_id IN (:ids) ORDER BY id
            """)
        .param("ids", itemIds)
        .query(
            (rs, n) ->
                new Call(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getBoolean(6),
                    rs.getString(7),
                    rs.getString(8),
                    rs.getLong(9),
                    rs.getObject(10, LocalDateTime.class)))
        .list()
        .stream()
        .collect(Collectors.groupingBy(Call::orderItemId));
  }

  /** Critical since before {@code limit}, no read-back call since, owner not yet told. */
  public List<Overdue> overdueCriticals(LocalDateTime limit, LocalDateTime oldest) {
    return jdbc.sql(
            """
            SELECT r.order_item_id, v.id, v.sid, r.critical_since FROM lab_result_sets r
              JOIN lab_visits v ON v.id = r.lab_visit_id
            WHERE r.critical AND r.critical_since <= :limit AND r.critical_since > :oldest
              AND v.status = 'OPEN'
              AND (r.escalated_at IS NULL OR r.escalated_at < r.critical_since)
              AND NOT EXISTS (SELECT 1 FROM lab_critical_calls c
                WHERE c.order_item_id = r.order_item_id AND c.outcome = 'INFORMED'
                  AND c.called_at > r.critical_since)
            ORDER BY r.critical_since LIMIT 100
            """)
        .param("limit", limit)
        .param("oldest", oldest)
        .query(
            (rs, n) ->
                new Overdue(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getString(3),
                    rs.getObject(4, LocalDateTime.class)))
        .list();
  }

  /** True for the one caller that may tell the owner about this value. */
  public boolean claimEscalation(Overdue o, LocalDateTime at) {
    return jdbc.sql(
                """
                UPDATE lab_result_sets SET escalated_at = :at
                WHERE order_item_id = :i AND critical AND critical_since = :since
                  AND (escalated_at IS NULL OR escalated_at < critical_since)
                """)
            .param("at", at)
            .param("i", o.orderItemId())
            .param("since", o.since())
            .update()
        == 1;
  }

  public void addHistory(long itemId, Change c) {
    jdbc.sql(
            """
            INSERT INTO lab_result_history (order_item_id, name, old_value, new_value, reason,
              changed_by, changed_at)
            VALUES (:i, :n, :o, :nv, :r, :by, :at)
            """)
        .param("i", itemId)
        .param("n", c.name())
        .param("o", c.oldValue())
        .param("nv", c.newValue())
        .param("r", c.reason())
        .param("by", c.by())
        .param("at", c.at())
        .update();
  }

  /** The ranges used were re-chosen (pregnancy changed before release). */
  public void updateFormat(long itemId, List<Applied> format) {
    jdbc.sql(
            "UPDATE lab_result_sets SET format = :f, version = version + 1 WHERE order_item_id = :i")
        .param("f", JSON.writeValueAsString(format))
        .param("i", itemId)
        .update();
  }

  public void setPregnant(long visitId, Boolean pregnant) {
    jdbc.sql("UPDATE lab_visits SET pregnant = :p, version = version + 1 WHERE id = :id")
        .param("p", pregnant)
        .param("id", visitId)
        .update();
  }
}
