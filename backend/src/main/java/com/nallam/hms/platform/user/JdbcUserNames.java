package com.nallam.hms.platform.user;

import com.nallam.hms.platform.api.security.UserNames;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcUserNames implements UserNames {

  private final JdbcClient jdbc;

  JdbcUserNames(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Map<Long, String> of(Collection<Long> userIds) {
    Map<Long, String> names = new HashMap<>();
    if (userIds.isEmpty()) {
      return names;
    }
    jdbc.sql("SELECT id, full_name FROM users WHERE id IN (:ids)")
        .param("ids", userIds)
        .query(
            rs -> {
              names.put(rs.getLong(1), rs.getString(2));
            });
    return names;
  }

  @Override
  public Map<Long, String> holding(String permission) {
    Map<Long, String> names = new java.util.LinkedHashMap<>();
    jdbc.sql(
            """
            SELECT u.id, u.full_name FROM users u
            JOIN role_permissions rp ON rp.role_id = u.role_id
            JOIN permissions p ON p.id = rp.permission_id
            WHERE p.code = :code AND u.status <> 'DISABLED'
            ORDER BY u.full_name
            """)
        .param("code", permission)
        .query(
            rs -> {
              names.put(rs.getLong(1), rs.getString(2));
            });
    return names;
  }
}
