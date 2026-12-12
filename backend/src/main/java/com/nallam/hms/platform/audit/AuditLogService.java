package com.nallam.hms.platform.audit;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.net.InetAddress;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The Audit Log screen (01-platform §3, §9): search, CSV export, chain status, own activity. */
@Service
public class AuditLogService {

  /** Search filters; dates are hospital calendar days, both ends included. */
  public record Filter(
      LocalDate from, LocalDate to, Long userId, String action, String entity, String reference) {}

  public record Row(
      long id,
      LocalDateTime at,
      Long userId,
      String username,
      String fullName,
      String action,
      String entity,
      String entityId,
      String details,
      String ip,
      String workstation) {}

  public record Page(List<Row> rows, long total, int page, int size) {}

  public record ChainStatus(boolean verified, Long firstBrokenId) {}

  public record UserChoice(long id, String username, String fullName) {}

  /** What the filter lists offer: every account and the actions and entities ever recorded. */
  public record Choices(List<UserChoice> users, List<String> actions, List<String> entities) {}

  public record Activity(LocalDateTime at, String action, String ip, String workstation) {}

  static final int PAGE_SIZE = 50;
  static final int MAX_EXPORT_ROWS = 20_000;
  static final int MAX_RANGE_DAYS = 366;

  private static final Logger log = LoggerFactory.getLogger(AuditLogService.class);
  private static final String FROM =
      " FROM audit_logs a LEFT JOIN users u ON u.id = a.user_id"
          + " LEFT JOIN workstations w ON w.id = a.workstation_id";

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final AuditChainVerifier verifier;
  private final Clock clock;

  AuditLogService(JdbcClient jdbc, AuditService audit, AuditChainVerifier verifier, Clock clock) {
    this.jdbc = jdbc;
    this.audit = audit;
    this.verifier = verifier;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public Page search(Filter filter, int page) {
    Where where = where(filter);
    long total =
        where.bind(jdbc.sql("SELECT COUNT(*)" + FROM + where.sql)).query(Long.class).single();
    int safePage = Math.max(page, 0);
    List<Row> rows =
        where
            .bind(
                jdbc.sql(
                    select()
                        + FROM
                        + where.sql
                        + " ORDER BY a.id DESC LIMIT :limit OFFSET :offset"))
            .param("limit", PAGE_SIZE)
            .param("offset", (long) safePage * PAGE_SIZE)
            .query(AuditLogService::row)
            .list();
    return new Page(rows, total, safePage, PAGE_SIZE);
  }

  /** Writes the matching rows as CSV and records who took them away (AUDIT_EXPORTED). */
  @Transactional
  public void export(Filter filter, AuthenticatedUser me, InetAddress client, Writer out) {
    Where where = where(filter);
    long total =
        where.bind(jdbc.sql("SELECT COUNT(*)" + FROM + where.sql)).query(Long.class).single();
    if (total > MAX_EXPORT_ROWS) {
      throw new BusinessRuleException(AuditLogError.EXPORT_TOO_LARGE, total, MAX_EXPORT_ROWS);
    }
    List<Row> rows =
        where
            .bind(jdbc.sql(select() + FROM + where.sql + " ORDER BY a.id"))
            .query(AuditLogService::row)
            .list();
    Map<String, Object> details = new LinkedHashMap<>();
    details.put("from", filter.from().toString());
    details.put("to", filter.to().toString());
    details.put("rows", rows.size());
    audit.record(
        new AuditService.Entry(
            AuditAction.AUDIT_EXPORTED,
            "AUDIT_LOG",
            null,
            me.userId(),
            details,
            client.getHostAddress(),
            me.workstationId()));
    log.info("Audit log exported rows={} by userId={}", rows.size(), me.userId());
    DateTimeFormatter time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    try {
      out.write("Timestamp,User,Name,Action,Entity,Reference,Details,IP,Workstation\r\n");
      for (Row r : rows) {
        out.write(
            String.join(
                    ",",
                    csv(r.at().format(time)),
                    csv(r.username()),
                    csv(r.fullName()),
                    csv(r.action()),
                    csv(r.entity()),
                    csv(r.entityId()),
                    csv(r.details()),
                    csv(r.ip()),
                    csv(r.workstation()))
                + "\r\n");
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Transactional(readOnly = true)
  public ChainStatus chain() {
    Optional<Long> broken = verifier.firstBrokenRow();
    return new ChainStatus(broken.isEmpty(), broken.orElse(null));
  }

  @Transactional(readOnly = true)
  public Choices choices() {
    return new Choices(
        jdbc.sql("SELECT id, username, full_name FROM users ORDER BY full_name")
            .query((rs, n) -> new UserChoice(rs.getLong(1), rs.getString(2), rs.getString(3)))
            .list(),
        jdbc.sql("SELECT DISTINCT action FROM audit_logs ORDER BY action")
            .query(String.class)
            .list(),
        jdbc.sql("SELECT DISTINCT entity FROM audit_logs ORDER BY entity")
            .query(String.class)
            .list());
  }

  /** Profile → My recent activity: the signed-in user's own last entries. */
  @Transactional(readOnly = true)
  public List<Activity> mine(long userId) {
    return jdbc.sql(
            "SELECT a.at, a.action, a.ip, w.code FROM audit_logs a"
                + " LEFT JOIN workstations w ON w.id = a.workstation_id"
                + " WHERE a.user_id = :u ORDER BY a.id DESC LIMIT 20")
        .param("u", userId)
        .query(
            (rs, n) ->
                new Activity(
                    rs.getObject(1, LocalDateTime.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4)))
        .list();
  }

  /** Today and the six days before, as the demo opens the log. */
  public Filter defaults(
      LocalDate from, LocalDate to, Long userId, String action, String entity, String reference) {
    LocalDate end = to != null ? to : LocalDate.now(clock);
    LocalDate start = from != null ? from : end.minusDays(6);
    if (start.isAfter(end) || start.plusDays(MAX_RANGE_DAYS).isBefore(end)) {
      throw new BusinessRuleException(AuditLogError.BAD_RANGE, MAX_RANGE_DAYS);
    }
    return new Filter(start, end, userId, blank(action), blank(entity), blank(reference));
  }

  private static String select() {
    return "SELECT a.id, a.at, a.user_id, u.username, u.full_name, a.action, a.entity,"
        + " a.entity_id, a.details, a.ip, w.code";
  }

  private static Row row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    long user = rs.getLong("user_id");
    return new Row(
        rs.getLong("id"),
        rs.getObject("at", LocalDateTime.class),
        rs.wasNull() ? null : user,
        rs.getString("username"),
        rs.getString("full_name"),
        rs.getString("action"),
        rs.getString("entity"),
        rs.getString("entity_id"),
        rs.getString("details"),
        rs.getString("ip"),
        rs.getString("code"));
  }

  private record Where(String sql, Map<String, Object> params) {
    JdbcClient.StatementSpec bind(JdbcClient.StatementSpec spec) {
      params.forEach(spec::param);
      return spec;
    }
  }

  private static Where where(Filter f) {
    List<String> parts = new ArrayList<>();
    Map<String, Object> params = new LinkedHashMap<>();
    parts.add("a.at >= :from AND a.at < :toExclusive");
    params.put("from", f.from().atStartOfDay());
    params.put("toExclusive", f.to().plusDays(1).atStartOfDay());
    if (f.userId() != null) {
      parts.add("a.user_id = :user");
      params.put("user", f.userId());
    }
    if (f.action() != null) {
      parts.add("a.action = :action");
      params.put("action", f.action());
    }
    if (f.entity() != null) {
      parts.add("a.entity = :entity");
      params.put("entity", f.entity());
    }
    if (f.reference() != null) {
      parts.add("a.entity_id = :ref");
      params.put("ref", f.reference());
    }
    return new Where(" WHERE " + String.join(" AND ", parts), params);
  }

  private static String blank(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  /**
   * Quotes a cell; a leading = + - @ (or tab / CR) is defused with an apostrophe so a spreadsheet
   * never runs it as a formula.
   */
  static String csv(String value) {
    if (value == null) {
      return "";
    }
    String safe = value;
    if (!safe.isEmpty() && "=+-@\t\r".indexOf(safe.charAt(0)) >= 0) {
      safe = "'" + safe;
    }
    return "\"" + safe.replace("\"", "\"\"") + "\"";
  }
}
