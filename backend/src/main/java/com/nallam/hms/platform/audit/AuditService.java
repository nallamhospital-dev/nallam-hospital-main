package com.nallam.hms.platform.audit;

import com.nallam.hms.platform.config.DbTime;
import com.nallam.hms.platform.config.HmsProperties;
import com.nallam.hms.platform.tracing.TraceIds;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one door to the audit trail (K14 §4, docs/ai/07 "Audit"). Writes inside the caller's
 * transaction, so an audited change and its audit row commit or roll back together.
 */
@Service
public class AuditService {

  private final JdbcClient jdbc;
  private final Clock clock;
  private final ZoneId zone;

  public AuditService(JdbcClient jdbc, Clock clock, HmsProperties properties) {
    this.jdbc = jdbc;
    this.clock = clock;
    this.zone = properties.timezone();
  }

  /**
   * Who did it and from where: {@code userId} is the acting (or, for a failed sign-in, the
   * targeted) account, {@code null} when unknown. {@code details} hold changed fields or reasons:
   * never passwords, codes, tokens or patient data.
   */
  public record Entry(
      AuditAction action,
      String entity,
      String entityId,
      Long userId,
      Map<String, ?> details,
      String ip,
      Long workstationId) {}

  @Transactional(propagation = Propagation.MANDATORY)
  public void record(Entry entry) {
    write(
        entry.action().name(),
        entry.entity(),
        entry.entityId(),
        entry.userId(),
        entry.details(),
        entry.ip(),
        entry.workstationId());
  }

  /** Module actions are plain codes (their enums live in the module); the chain is the same. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void write(
      String action,
      String entity,
      String entityId,
      Long userId,
      Map<String, ?> details,
      String ip,
      Long workstationId) {
    AuditHasher.refuseDecimals(details);
    String prevHash =
        jdbc.sql("SELECT last_hash FROM audit_chain_head WHERE id = 1 FOR UPDATE")
            .query(String.class)
            .single();
    Instant at = DbTime.millis(clock.instant());
    String traceId = TraceIds.current();
    AuditHasher.Row row =
        new AuditHasher.Row(
            at, userId, action, entity, entityId, details, ip, workstationId, traceId);
    String hash = AuditHasher.hash(prevHash, row);
    String canonical = AuditHasher.canonicalDetails(details);
    jdbc.sql(
            """
            INSERT INTO audit_logs
              (at, user_id, action, entity, entity_id, details, ip, workstation_id, trace_id,
               prev_hash, hash)
            VALUES (:at, :user, :action, :entity, :entityId, :details, :ip, :ws, :trace, :prev, :hash)
            """)
        .param("at", DbTime.toDb(at, zone))
        .param("user", userId)
        .param("action", row.action())
        .param("entity", entity)
        .param("entityId", entityId)
        .param("details", canonical.isEmpty() ? null : canonical)
        .param("ip", ip)
        .param("ws", workstationId)
        .param("trace", traceId)
        .param("prev", prevHash)
        .param("hash", hash)
        .update();
    jdbc.sql(
            "UPDATE audit_chain_head SET last_hash = :hash, last_id = LAST_INSERT_ID() WHERE id = 1")
        .param("hash", hash)
        .update();
  }
}
