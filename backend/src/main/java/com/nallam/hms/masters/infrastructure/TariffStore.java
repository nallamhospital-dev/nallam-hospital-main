package com.nallam.hms.masters.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/**
 * SQL for the price list. A rate is never overwritten without its history row: {@link #insert} and
 * {@link #update} write both in the caller's transaction.
 */
@Repository
public class TariffStore {

  public record Row(
      long id,
      String code,
      String name,
      String category,
      String chargeGroup,
      BigDecimal rate,
      String unit,
      boolean opAllowed,
      boolean ipAllowed,
      boolean nonPayable,
      boolean active,
      int version) {}

  public record Fields(
      String name,
      String category,
      String chargeGroup,
      BigDecimal rate,
      String unit,
      boolean opAllowed,
      boolean ipAllowed,
      boolean nonPayable,
      boolean active) {}

  public record Change(
      long id,
      int version,
      BigDecimal oldRate,
      BigDecimal newRate,
      String reason,
      LocalDateTime changedAt,
      long changedBy) {}

  private static final String COLUMNS =
      "id, code, name, category, charge_group, rate, unit, op_allowed, ip_allowed, non_payable,"
          + " active, version";

  private final JdbcClient jdbc;

  TariffStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public boolean codeTaken(String code) {
    return jdbc.sql("SELECT COUNT(*) FROM tariff WHERE code = :code")
            .param("code", code)
            .query(Long.class)
            .single()
        > 0;
  }

  public long insert(String code, Fields f, String reason, LocalDateTime at, long by) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO tariff (code, name, category, charge_group, rate, unit, op_allowed,
              ip_allowed, non_payable, active, updated_at, updated_by)
            VALUES (:code, :name, :category, :grp, :rate, :unit, :op, :ip, :np, :active, :at, :by)
            """)
        .param("code", code)
        .param("name", f.name())
        .param("category", f.category())
        .param("grp", f.chargeGroup())
        .param("rate", f.rate())
        .param("unit", f.unit())
        .param("op", f.opAllowed())
        .param("ip", f.ipAllowed())
        .param("np", f.nonPayable())
        .param("active", f.active())
        .param("at", at)
        .param("by", by)
        .update(key, "id");
    long id = java.util.Objects.requireNonNull(key.getKey()).longValue();
    history(id, 0, null, f.rate(), reason, at, by);
    return id;
  }

  /**
   * Saves the fields when the row is still at {@code version}; a new rate adds a history row.
   *
   * @return the old rate, or empty when the row was changed by someone else meanwhile
   */
  public Optional<BigDecimal> update(
      long id, int version, Fields f, String reason, LocalDateTime at, long by) {
    Row before = find(id).orElse(null);
    if (before == null || before.version() != version) {
      return Optional.empty();
    }
    int changed =
        jdbc.sql(
                """
                UPDATE tariff SET name = :name, category = :category, charge_group = :grp,
                  rate = :rate, unit = :unit, op_allowed = :op, ip_allowed = :ip,
                  non_payable = :np, active = :active, updated_at = :at, updated_by = :by,
                  version = version + 1
                WHERE id = :id AND version = :version
                """)
            .param("name", f.name())
            .param("category", f.category())
            .param("grp", f.chargeGroup())
            .param("rate", f.rate())
            .param("unit", f.unit())
            .param("op", f.opAllowed())
            .param("ip", f.ipAllowed())
            .param("np", f.nonPayable())
            .param("active", f.active())
            .param("at", at)
            .param("by", by)
            .param("id", id)
            .param("version", version)
            .update();
    if (changed == 0) {
      return Optional.empty();
    }
    if (before.rate().compareTo(f.rate()) != 0) {
      history(id, version + 1, before.rate(), f.rate(), reason, at, by);
    }
    return Optional.of(before.rate());
  }

  /** Codes are fixed once saved; only the fee rows made with a placeholder are renamed. */
  public void rename(long id, String code) {
    jdbc.sql("UPDATE tariff SET code = :code WHERE id = :id")
        .param("code", code)
        .param("id", id)
        .update();
  }

  public Optional<Row> find(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM tariff WHERE id = :id")
        .param("id", id)
        .query(TariffStore::row)
        .optional();
  }

  public List<Row> byIds(Collection<Long> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    return jdbc.sql("SELECT " + COLUMNS + " FROM tariff WHERE id IN (:ids)")
        .param("ids", ids)
        .query(TariffStore::row)
        .list();
  }

  /** Active, OP-billable rows matching code or name; the bill screen's picker. */
  public List<Row> searchBillable(String q, Collection<String> categories, int limit) {
    String like =
        "%"
            + (q == null ? "" : q.strip().replace("\\", "").replace("%", "").replace("_", ""))
            + "%";
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM tariff WHERE active = TRUE AND op_allowed = TRUE AND non_payable = FALSE"
                + " AND category IN (:cats)"
                // A LAB row without lab details has no tube or report, so it cannot be done (B-14).
                + " AND (category <> 'LAB' OR id IN (SELECT tariff_id FROM lab_tests))"
                + " AND (code LIKE :q OR name LIKE :q) ORDER BY name LIMIT :n")
        .param("cats", categories)
        .param("q", like)
        .param("n", limit)
        .query(TariffStore::row)
        .list();
  }

  public List<Row> inCategories(Collection<String> categories) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM tariff WHERE category IN (:cats) ORDER BY code")
        .param("cats", categories)
        .query(TariffStore::row)
        .list();
  }

  public List<Change> history(long tariffId) {
    return jdbc.sql(
            """
            SELECT id, version, old_rate, new_rate, reason, changed_at, changed_by
            FROM tariff_history WHERE tariff_id = :id ORDER BY changed_at DESC, id DESC
            """)
        .param("id", tariffId)
        .query(
            (rs, n) ->
                new Change(
                    rs.getLong(1),
                    rs.getInt(2),
                    rs.getBigDecimal(3),
                    rs.getBigDecimal(4),
                    rs.getString(5),
                    rs.getObject(6, LocalDateTime.class),
                    rs.getLong(7)))
        .list();
  }

  private void history(
      long id,
      int version,
      BigDecimal oldRate,
      BigDecimal newRate,
      String reason,
      LocalDateTime at,
      long by) {
    jdbc.sql(
            """
            INSERT INTO tariff_history (tariff_id, version, old_rate, new_rate, reason, changed_at,
              changed_by)
            VALUES (:id, :version, :old, :new, :reason, :at, :by)
            """)
        .param("id", id)
        .param("version", version)
        .param("old", oldRate)
        .param("new", newRate)
        .param("reason", reason)
        .param("at", at)
        .param("by", by)
        .update();
  }

  private static Row row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    return new Row(
        rs.getLong("id"),
        rs.getString("code"),
        rs.getString("name"),
        rs.getString("category"),
        rs.getString("charge_group"),
        rs.getBigDecimal("rate"),
        rs.getString("unit"),
        rs.getBoolean("op_allowed"),
        rs.getBoolean("ip_allowed"),
        rs.getBoolean("non_payable"),
        rs.getBoolean("active"),
        rs.getInt("version"));
  }
}
