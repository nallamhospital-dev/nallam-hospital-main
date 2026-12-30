package com.nallam.hms.platform.user;

import com.nallam.hms.platform.api.security.Signatories;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcSignatories implements Signatories {

  private static final String SELECT =
      """
      SELECT u.id, u.full_name, u.qualification, u.council_reg_no, u.signature_file_id FROM users u
      WHERE u.signatory AND u.status <> 'DISABLED' AND TRIM(COALESCE(u.qualification, '')) <> ''
        AND TRIM(COALESCE(u.council_reg_no, '')) <> ''
      """;

  private final JdbcClient jdbc;

  JdbcSignatories(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Signatory> of(long userId) {
    return jdbc.sql(SELECT + " AND u.id = :id")
        .param("id", userId)
        .query(JdbcSignatories::row)
        .optional();
  }

  @Override
  public List<Signatory> holding(String permission) {
    return jdbc.sql(
            SELECT
                + """
                 AND EXISTS (SELECT 1 FROM role_permissions rp
                  JOIN permissions p ON p.id = rp.permission_id
                  WHERE rp.role_id = u.role_id AND p.code = :code)
                ORDER BY u.full_name
                """)
        .param("code", permission)
        .query(JdbcSignatories::row)
        .list();
  }

  private static Signatory row(ResultSet rs, int n) throws SQLException {
    return new Signatory(
        rs.getLong(1),
        rs.getString(2),
        rs.getString(3),
        rs.getString(4),
        rs.getObject(5, Long.class));
  }
}
