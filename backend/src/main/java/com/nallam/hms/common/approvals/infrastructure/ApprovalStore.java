package com.nallam.hms.common.approvals.infrastructure;

import com.nallam.hms.common.approvals.api.ApprovalType;
import com.nallam.hms.common.approvals.domain.ApprovalStatus;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** SQL for approval_requests; the only class that touches it. */
@Repository
public class ApprovalStore {

  public record Stored(
      long id,
      ApprovalType type,
      String refType,
      long refId,
      String refLabel,
      Long patientId,
      BigDecimal amount,
      BigDecimal pct,
      String reason,
      Map<String, String> snapshot,
      ApprovalStatus status,
      long requestedBy,
      LocalDateTime requestedAt,
      Long decidedBy,
      LocalDateTime decidedAt,
      String decisionNote,
      int version) {}

  public record NewRow(
      ApprovalType type,
      String refType,
      long refId,
      String refLabel,
      Long patientId,
      BigDecimal amount,
      BigDecimal pct,
      String reason,
      Map<String, String> snapshot,
      ApprovalStatus status,
      long requestedBy,
      LocalDateTime requestedAt,
      Long decidedBy,
      LocalDateTime decidedAt) {}

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final TypeReference<Map<String, String>> TEXT_MAP = new TypeReference<>() {};

  private static final String COLUMNS =
      "id, type, ref_type, ref_id, ref_label, patient_id, amount, pct, reason, snapshot, status,"
          + " requested_by, requested_at, decided_by, decided_at, decision_note, version";

  private final JdbcClient jdbc;

  ApprovalStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long insert(NewRow r) {
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO approval_requests (type, ref_type, ref_id, ref_label, patient_id, amount,
              pct, reason, snapshot, status, requested_by, requested_at, decided_by, decided_at)
            VALUES (:type, :refType, :refId, :label, :patient, :amount, :pct, :reason,
              CAST(:snapshot AS JSON), :status, :by, :at, :decidedBy, :decidedAt)
            """)
        .param("type", r.type().name())
        .param("refType", r.refType())
        .param("refId", r.refId())
        .param("label", r.refLabel())
        .param("patient", r.patientId())
        .param("amount", r.amount())
        .param("pct", r.pct())
        .param("reason", r.reason())
        .param(
            "snapshot",
            r.snapshot() == null || r.snapshot().isEmpty()
                ? null
                : JSON.writeValueAsString(r.snapshot()))
        .param("status", r.status().name())
        .param("by", r.requestedBy())
        .param("at", r.requestedAt())
        .param("decidedBy", r.decidedBy())
        .param("decidedAt", r.decidedAt())
        .update(key, "id");
    return key.getKeyAs(Number.class).longValue();
  }

  public Optional<Stored> lock(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM approval_requests WHERE id = :id FOR UPDATE")
        .param("id", id)
        .query(ApprovalStore::stored)
        .optional();
  }

  /** PENDING requests of these types not raised by this user, oldest first (K14 §1). */
  public List<Stored> pending(Collection<ApprovalType> types, long notBy) {
    if (types.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM approval_requests WHERE status = 'PENDING' AND type IN (:types)"
                + " AND requested_by <> :me ORDER BY requested_at, id LIMIT 500")
        .param("types", types.stream().map(Enum::name).toList())
        .param("me", notBy)
        .query(ApprovalStore::stored)
        .list();
  }

  public boolean decide(
      long id, int version, ApprovalStatus to, Long by, LocalDateTime at, String note) {
    return jdbc.sql(
                """
                UPDATE approval_requests SET status = :to, decided_by = :by, decided_at = :at,
                  decision_note = :note, version = version + 1
                WHERE id = :id AND version = :version AND status = 'PENDING'
                """)
            .param("to", to.name())
            .param("by", by)
            .param("at", at)
            .param("note", note)
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  private static Stored stored(ResultSet rs, int row) throws SQLException {
    String snapshot = rs.getString("snapshot");
    return new Stored(
        rs.getLong("id"),
        ApprovalType.valueOf(rs.getString("type")),
        rs.getString("ref_type"),
        rs.getLong("ref_id"),
        rs.getString("ref_label"),
        (Long) rs.getObject("patient_id", Long.class),
        rs.getBigDecimal("amount"),
        rs.getBigDecimal("pct"),
        rs.getString("reason"),
        snapshot == null ? Map.of() : JSON.readValue(snapshot, TEXT_MAP),
        ApprovalStatus.valueOf(rs.getString("status")),
        rs.getLong("requested_by"),
        rs.getObject("requested_at", LocalDateTime.class),
        (Long) rs.getObject("decided_by", Long.class),
        rs.getObject("decided_at", LocalDateTime.class),
        rs.getString("decision_note"),
        rs.getInt("version"));
  }
}
