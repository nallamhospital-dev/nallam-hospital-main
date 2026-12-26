package com.nallam.hms.masters.infrastructure;

import com.nallam.hms.masters.domain.LabTestRules;
import com.nallam.hms.masters.domain.LabTestRules.Parameter;
import com.nallam.hms.masters.domain.LabTestRules.Range;
import com.nallam.hms.masters.domain.LabTestRules.Test;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** SQL for the lab details of price-list rows; the price itself stays with {@link TariffStore}. */
@Repository
public class LabTestStore {

  /** {@code tariffVersion}: the price-list row's own version, needed to save the price. */
  public record Row(
      long id,
      Test test,
      boolean active,
      int version,
      int tariffVersion,
      LocalDateTime updatedAt,
      Long updatedBy) {}

  public record Version(
      int version, List<String> changes, String reason, LocalDateTime at, long by) {}

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final JdbcClient jdbc;

  LabTestStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Every test, or only {@code ids} when given; result rows and ranges in report order. */
  public List<Row> tests(Collection<Long> ids) {
    if (ids != null && ids.isEmpty()) {
      return List.of();
    }
    String only = ids == null ? "" : " AND t.id IN (:ids)";
    Map<Long, List<Parameter>> parameters = parameters(only, ids);
    return with(
            """
            SELECT t.id, t.code, t.name, t.rate, t.active, t.version AS tariff_version, l.*
            FROM lab_tests l JOIN tariff t ON t.id = l.tariff_id WHERE t.category = 'LAB'
            """
                + only
                + " ORDER BY t.name",
            ids)
        .query((rs, n) -> row(rs, parameters.getOrDefault(rs.getLong("id"), List.of())))
        .list();
  }

  private Map<Long, List<Parameter>> parameters(String only, Collection<Long> ids) {
    Map<Long, List<Range>> ranges = new HashMap<>();
    with(
            """
            SELECT r.* FROM lab_parameter_ranges r JOIN lab_test_parameters p ON p.id = r.parameter_id
            JOIN tariff t ON t.id = p.tariff_id WHERE 1 = 1
            """
                + only
                + " ORDER BY r.parameter_id, r.sort_order",
            ids)
        .query(
            rs -> {
              ranges
                  .computeIfAbsent(rs.getLong("parameter_id"), k -> new ArrayList<>())
                  .add(
                      new Range(
                          rs.getString("label"),
                          rs.getString("sex"),
                          rs.getInt("age_from_days"),
                          (Integer) rs.getObject("age_to_days", Integer.class),
                          rs.getBoolean("pregnant"),
                          LabTestRules.number(rs.getBigDecimal("low")),
                          LabTestRules.number(rs.getBigDecimal("high")),
                          LabTestRules.number(rs.getBigDecimal("crit_low")),
                          LabTestRules.number(rs.getBigDecimal("crit_high"))));
            });
    Map<Long, List<Parameter>> out = new HashMap<>();
    with(
            """
            SELECT p.* FROM lab_test_parameters p JOIN tariff t ON t.id = p.tariff_id WHERE 1 = 1
            """
                + only
                + " ORDER BY p.tariff_id, p.sort_order",
            ids)
        .query(
            rs -> {
              out.computeIfAbsent(rs.getLong("tariff_id"), k -> new ArrayList<>())
                  .add(
                      new Parameter(
                          rs.getString("name"),
                          rs.getString("kind"),
                          rs.getString("unit"),
                          LabTestRules.number(rs.getBigDecimal("low")),
                          LabTestRules.number(rs.getBigDecimal("high")),
                          LabTestRules.number(rs.getBigDecimal("crit_low")),
                          LabTestRules.number(rs.getBigDecimal("crit_high")),
                          rs.getString("expected"),
                          ranges.get(rs.getLong("id"))));
            });
    return out;
  }

  private JdbcClient.StatementSpec with(String sql, Collection<Long> ids) {
    JdbcClient.StatementSpec spec = jdbc.sql(sql);
    return ids == null ? spec : spec.param("ids", ids);
  }

  private static Row row(ResultSet rs, List<Parameter> parameters) throws SQLException {
    return new Row(
        rs.getLong("id"),
        new Test(
            rs.getString("code"),
            rs.getString("name"),
            rs.getBigDecimal("rate"),
            rs.getString("department"),
            rs.getString("sample_type"),
            rs.getString("container"),
            rs.getInt("tat_hours"),
            rs.getString("method"),
            rs.getString("report_note"),
            rs.getBoolean("rx_required"),
            rs.getBoolean("consent_required"),
            rs.getBoolean("confidential"),
            rs.getString("notifiable"),
            parameters),
        rs.getBoolean("active"),
        rs.getInt("l.version"),
        rs.getInt("tariff_version"),
        rs.getObject("l.updated_at", LocalDateTime.class),
        (Long) rs.getObject("l.updated_by", Long.class));
  }

  /** Holds the row so two people saving the same test come one after the other. */
  public Integer lockVersion(long id) {
    return jdbc.sql("SELECT version FROM lab_tests WHERE tariff_id = :id FOR UPDATE")
        .param("id", id)
        .query(Integer.class)
        .optional()
        .orElse(null);
  }

  public boolean nameTaken(String name, long exceptId) {
    return jdbc.sql(
                "SELECT COUNT(*) FROM tariff WHERE category = 'LAB' AND id <> :id"
                    + " AND LOWER(name) = LOWER(:name)")
            .param("id", exceptId)
            .param("name", name)
            .query(Long.class)
            .single()
        > 0;
  }

  public void insert(long id, Test t, LocalDateTime at, long by) {
    fields(
            jdbc.sql(
                """
                INSERT INTO lab_tests (tariff_id, department, sample_type, container, tat_hours,
                  method, report_note, rx_required, consent_required, confidential, notifiable,
                  version, updated_at, updated_by)
                VALUES (:id, :department, :sample, :container, :tat, :method, :note, :rx, :consent,
                  :confidential, :notifiable, 1, :at, :by)
                """),
            id,
            t,
            at,
            by)
        .update();
    insertParameters(id, t.parameters());
  }

  public void update(long id, Test t, LocalDateTime at, long by) {
    fields(
            jdbc.sql(
                """
                UPDATE lab_tests SET department = :department, sample_type = :sample,
                  container = :container, tat_hours = :tat, method = :method, report_note = :note,
                  rx_required = :rx, consent_required = :consent, confidential = :confidential,
                  notifiable = :notifiable, version = version + 1, updated_at = :at,
                  updated_by = :by
                WHERE tariff_id = :id
                """),
            id,
            t,
            at,
            by)
        .update();
    jdbc.sql("DELETE FROM lab_test_parameters WHERE tariff_id = :id").param("id", id).update();
    insertParameters(id, t.parameters());
  }

  private static JdbcClient.StatementSpec fields(
      JdbcClient.StatementSpec spec, long id, Test t, LocalDateTime at, long by) {
    return spec.param("id", id)
        .param("department", t.department())
        .param("sample", t.sampleType())
        .param("container", t.container())
        .param("tat", t.tatHours())
        .param("method", t.method())
        .param("note", t.note())
        .param("rx", t.rxRequired())
        .param("consent", t.consentRequired())
        .param("confidential", t.confidential())
        .param("notifiable", t.notifiable())
        .param("at", at)
        .param("by", by);
  }

  private void insertParameters(long id, List<Parameter> parameters) {
    int order = 1;
    for (Parameter p : parameters) {
      GeneratedKeyHolder key = new GeneratedKeyHolder();
      jdbc.sql(
              """
              INSERT INTO lab_test_parameters (tariff_id, sort_order, name, kind, unit, low, high,
                crit_low, crit_high, expected)
              VALUES (:id, :order, :name, :kind, :unit, :low, :high, :cLow, :cHigh, :expected)
              """)
          .param("id", id)
          .param("order", order++)
          .param("name", p.name())
          .param("kind", p.kind())
          .param("unit", p.unit())
          .param("low", p.low())
          .param("high", p.high())
          .param("cLow", p.critLow())
          .param("cHigh", p.critHigh())
          .param("expected", p.expected())
          .update(key, "id");
      long parameterId = key.getKeyAs(Number.class).longValue();
      int n = 1;
      for (Range r : p.ranges()) {
        jdbc.sql(
                """
                INSERT INTO lab_parameter_ranges (parameter_id, sort_order, label, sex,
                  age_from_days, age_to_days, pregnant, low, high, crit_low, crit_high)
                VALUES (:id, :order, :label, :sex, :from, :to, :pregnant, :low, :high, :cLow,
                  :cHigh)
                """)
            .param("id", parameterId)
            .param("order", n++)
            .param("label", r.label())
            .param("sex", r.sex())
            .param("from", r.ageFromDays())
            .param("to", r.ageToDays())
            .param("pregnant", r.pregnant())
            .param("low", r.low())
            .param("high", r.high())
            .param("cLow", r.critLow())
            .param("cHigh", r.critHigh())
            .update();
      }
    }
  }

  /** The version just saved, in full. */
  public void addVersion(
      Row saved, List<String> changes, String reason, LocalDateTime at, long by) {
    jdbc.sql(
            """
            INSERT INTO lab_test_versions (tariff_id, version, snapshot, changes, reason,
              changed_at, changed_by)
            VALUES (:id, :version, :snapshot, :changes, :reason, :at, :by)
            """)
        .param("id", saved.id())
        .param("version", saved.version())
        .param("snapshot", JSON.writeValueAsString(saved.test()))
        .param("changes", JSON.writeValueAsString(changes))
        .param("reason", reason)
        .param("at", at)
        .param("by", by)
        .update();
  }

  public List<Version> versions(long id) {
    return jdbc.sql(
            """
            SELECT version, changes, reason, changed_at, changed_by FROM lab_test_versions
            WHERE tariff_id = :id ORDER BY version DESC
            """)
        .param("id", id)
        .query(
            (rs, n) ->
                new Version(
                    rs.getInt(1),
                    Arrays.asList(JSON.readValue(rs.getString(2), String[].class)),
                    rs.getString(3),
                    rs.getObject(4, LocalDateTime.class),
                    rs.getLong(5)))
        .list();
  }
}
