package com.nallam.hms.platform.notifications;

import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stores bell messages and answers "what may this person see" (01-platform §4.9). */
@Service
class NotificationStore implements NotificationService {

  /** Who is asking: their account, their role, and whether they hold alerts.all. */
  record Reader(long userId, long roleId, boolean seesAll) {}

  record Item(
      long id,
      String type,
      String severity,
      String title,
      String message,
      String refType,
      String refId,
      String performedBy,
      OffsetDateTime createdAt,
      boolean read) {}

  /** Published so open screens are told after the message is committed. */
  record Sent(Set<Long> roleIds, Long targetUserId) {}

  private static final Logger log = LoggerFactory.getLogger(NotificationStore.class);

  private static final String VISIBLE =
      " (:all OR n.target_user_id = :user OR EXISTS (SELECT 1 FROM notification_roles r"
          + " WHERE r.notification_id = n.id AND r.role_id = :role))";

  private final JdbcClient jdbc;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  NotificationStore(JdbcClient jdbc, ApplicationEventPublisher events, Clock clock) {
    this.clock = clock;
    this.jdbc = jdbc;
    this.events = events;
  }

  @Override
  @Transactional
  public long send(Notice notice) {
    Set<Long> roleIds =
        notice.roleCodes().stream()
            .map(
                code ->
                    jdbc.sql("SELECT id FROM roles WHERE code = :c")
                        .param("c", code)
                        .query(Long.class)
                        .optional()
                        .orElseThrow(() -> new IllegalArgumentException("No such role: " + code)))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            "INSERT INTO notifications (type, severity, title, message, target_user_id, ref_type,"
                + " ref_id, performed_by) VALUES (:type, :sev, :title, :msg, :user, :refType,"
                + " :refId, :by)")
        .param("type", notice.type())
        .param("sev", notice.severity().name().toLowerCase(Locale.ROOT))
        .param("title", cut(notice.title(), 150))
        .param("msg", cut(notice.message(), 500))
        .param("user", notice.targetUserId())
        .param("refType", notice.refType())
        .param("refId", notice.refId())
        .param("by", notice.performedBy())
        .update(key, "id");
    long id = key.getKeyAs(Number.class).longValue();
    for (long roleId : roleIds) {
      jdbc.sql("INSERT INTO notification_roles (notification_id, role_id) VALUES (:n, :r)")
          .param("n", id)
          .param("r", roleId)
          .update();
    }
    events.publishEvent(new Sent(roleIds, notice.targetUserId()));
    log.info("Notification sent id={} type={} roles={}", id, notice.type(), notice.roleCodes());
    return id;
  }

  @Override
  @Transactional
  public void close(String type, String refId) {
    jdbc.sql(
            "UPDATE notifications SET closed_at = CURRENT_TIMESTAMP(3)"
                + " WHERE type = :t AND ref_id = :r AND closed_at IS NULL")
        .param("t", type)
        .param("r", refId)
        .update();
  }

  @Transactional(readOnly = true)
  List<Item> latest(Reader reader, int limit) {
    return jdbc.sql(
            "SELECT n.id, n.type, n.severity, n.title, n.message, n.ref_type, n.ref_id,"
                + " u.full_name, n.created_at,"
                + " EXISTS (SELECT 1 FROM notification_reads x WHERE x.notification_id = n.id"
                + " AND x.user_id = :user) AS is_read"
                + " FROM notifications n LEFT JOIN users u ON u.id = n.performed_by"
                + " WHERE n.closed_at IS NULL AND"
                + VISIBLE
                + " ORDER BY n.created_at DESC, n.id DESC LIMIT :limit")
        .param("all", reader.seesAll())
        .param("user", reader.userId())
        .param("role", reader.roleId())
        .param("limit", limit)
        .query(
            (rs, row) ->
                new Item(
                    rs.getLong("id"),
                    rs.getString("type"),
                    rs.getString("severity"),
                    rs.getString("title"),
                    rs.getString("message"),
                    rs.getString("ref_type"),
                    rs.getString("ref_id"),
                    rs.getString("full_name"),
                    rs.getObject("created_at", LocalDateTime.class)
                        .atZone(clock.getZone())
                        .toOffsetDateTime(),
                    rs.getBoolean("is_read")))
        .list();
  }

  @Transactional(readOnly = true)
  long unread(Reader reader) {
    return jdbc.sql(
            "SELECT COUNT(*) FROM notifications n WHERE n.closed_at IS NULL AND"
                + VISIBLE
                + " AND NOT EXISTS (SELECT 1 FROM notification_reads x"
                + " WHERE x.notification_id = n.id AND x.user_id = :user)")
        .param("all", reader.seesAll())
        .param("user", reader.userId())
        .param("role", reader.roleId())
        .query(Long.class)
        .single();
  }

  /** Marks one message read; a message the reader may not see is "not found", never a hint. */
  @Transactional
  boolean markRead(Reader reader, long id) {
    boolean visible =
        jdbc.sql("SELECT COUNT(*) FROM notifications n WHERE n.id = :id AND" + VISIBLE)
                .param("id", id)
                .param("all", reader.seesAll())
                .param("user", reader.userId())
                .param("role", reader.roleId())
                .query(Long.class)
                .single()
            > 0;
    if (visible) {
      jdbc.sql("INSERT IGNORE INTO notification_reads (notification_id, user_id) VALUES (:n, :u)")
          .param("n", id)
          .param("u", reader.userId())
          .update();
    }
    return visible;
  }

  @Transactional
  void markAllRead(Reader reader) {
    jdbc.sql(
            "INSERT IGNORE INTO notification_reads (notification_id, user_id)"
                + " SELECT n.id, :user FROM notifications n WHERE n.closed_at IS NULL AND"
                + VISIBLE)
        .param("all", reader.seesAll())
        .param("user", reader.userId())
        .param("role", reader.roleId())
        .update();
  }

  private static String cut(String text, int max) {
    return text.length() <= max ? text : text.substring(0, max - 1) + "…";
  }
}
