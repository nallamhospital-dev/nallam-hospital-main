package com.nallam.hms.platform.audit;

import com.nallam.hms.platform.config.DbTime;
import com.nallam.hms.platform.config.HmsProperties;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recomputes the audit chain row by row (01-platform §4.11). The nightly job and the Audit Log
 * screen's "chain status" use it; any edited, removed or inserted row breaks the chain.
 */
@Service
public class AuditChainVerifier {

  private final JdbcClient jdbc;
  private final ZoneId zone;

  public AuditChainVerifier(JdbcClient jdbc, HmsProperties properties) {
    this.jdbc = jdbc;
    this.zone = properties.timezone();
  }

  /** The id of the first row that does not fit the chain, or empty when the chain is whole. */
  @Transactional(readOnly = true)
  public Optional<Long> firstBrokenRow() {
    String[] expectedPrev = {AuditHasher.GENESIS};
    Long[] broken = {null};
    jdbc.sql(
            "SELECT id, at, user_id, action, entity, entity_id, details, ip, workstation_id,"
                + " trace_id, prev_hash, hash FROM audit_logs ORDER BY id")
        .query(
            (ResultSet rs) -> {
              if (broken[0] != null) {
                return;
              }
              long id = rs.getLong("id");
              AuditHasher.Row row = toRow(rs);
              String prev = rs.getString("prev_hash");
              String hash = rs.getString("hash");
              if (!prev.equals(expectedPrev[0]) || !hash.equals(AuditHasher.hash(prev, row))) {
                broken[0] = id;
                return;
              }
              expectedPrev[0] = hash;
            });
    if (broken[0] == null) {
      String head =
          jdbc.sql("SELECT last_hash FROM audit_chain_head WHERE id = 1")
              .query(String.class)
              .single();
      if (!head.equals(expectedPrev[0])) {
        broken[0] = -1L;
      }
    }
    return Optional.ofNullable(broken[0]);
  }

  private AuditHasher.Row toRow(ResultSet rs) throws SQLException {
    long user = rs.getLong("user_id");
    Long userId = rs.wasNull() ? null : user;
    long ws = rs.getLong("workstation_id");
    Long workstationId = rs.wasNull() ? null : ws;
    return new AuditHasher.Row(
        DbTime.fromDb(rs.getObject("at", LocalDateTime.class), zone),
        userId,
        rs.getString("action"),
        rs.getString("entity"),
        rs.getString("entity_id"),
        AuditHasher.parseDetails(rs.getString("details")),
        rs.getString("ip"),
        workstationId,
        rs.getString("trace_id"));
  }
}
