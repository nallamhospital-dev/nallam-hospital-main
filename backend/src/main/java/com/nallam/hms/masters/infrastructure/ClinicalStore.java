package com.nallam.hms.masters.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for departments, doctors and their OP days, bed categories, wards and beds. */
@Repository
public class ClinicalStore {

  public record Department(long id, String code, String name, boolean active, int version) {}

  public record Doctor(
      long id,
      Long userId,
      long departmentId,
      String name,
      String qualification,
      String registrationNo,
      String room,
      String phone,
      long feeNewTariffId,
      long feeRevisitTariffId,
      long ipVisitTariffId,
      boolean active,
      int version) {}

  public record DoctorFields(
      Long userId,
      long departmentId,
      String name,
      String qualification,
      String registrationNo,
      String room,
      String phone,
      boolean active) {}

  public record Schedule(int weekday, LocalTime start, LocalTime end) {}

  public record BedCategory(
      String code,
      String label,
      Long bedTariffId,
      Long nursingTariffId,
      BigDecimal suggestedAdvance) {}

  public record Ward(
      long id,
      String code,
      String name,
      String category,
      String floor,
      boolean active,
      int version) {}

  public record Bed(long id, long wardId, String code, boolean active) {}

  private final JdbcClient jdbc;

  ClinicalStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  // ---- departments

  public List<Department> departments() {
    return jdbc.sql("SELECT id, code, name, active, version FROM departments ORDER BY name")
        .query(ClinicalStore::department)
        .list();
  }

  public Optional<Department> department(long id) {
    return jdbc.sql("SELECT id, code, name, active, version FROM departments WHERE id = :id")
        .param("id", id)
        .query(ClinicalStore::department)
        .optional();
  }

  public boolean departmentTaken(String column, String value, Long exceptId) {
    return jdbc.sql(
                "SELECT COUNT(*) FROM departments WHERE "
                    + column
                    + " = :v AND (:except IS NULL OR id <> :except)")
            .param("v", value)
            .param("except", exceptId)
            .query(Long.class)
            .single()
        > 0;
  }

  public long insertDepartment(String code, String name, LocalDateTime at, long by) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO departments (code, name, updated_at, updated_by)
            VALUES (:code, :name, :at, :by)
            """)
        .param("code", code)
        .param("name", name)
        .param("at", at)
        .param("by", by)
        .update(key, "id");
    return java.util.Objects.requireNonNull(key.getKey()).longValue();
  }

  public boolean updateDepartment(
      long id, int version, String name, boolean active, LocalDateTime at, long by) {
    return jdbc.sql(
                """
                UPDATE departments SET name = :name, active = :active, updated_at = :at,
                  updated_by = :by, version = version + 1
                WHERE id = :id AND version = :version
                """)
            .param("name", name)
            .param("active", active)
            .param("at", at)
            .param("by", by)
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  public long activeDoctorsIn(long departmentId) {
    return jdbc.sql("SELECT COUNT(*) FROM doctors WHERE department_id = :d AND active = TRUE")
        .param("d", departmentId)
        .query(Long.class)
        .single();
  }

  // ---- doctors

  private static final String DOCTOR_COLUMNS =
      "id, user_id, department_id, name, qualification, registration_no, room, phone,"
          + " fee_new_tariff_id, fee_revisit_tariff_id, ip_visit_tariff_id, active, version";

  public List<Doctor> doctors() {
    return jdbc.sql("SELECT " + DOCTOR_COLUMNS + " FROM doctors ORDER BY name")
        .query(ClinicalStore::doctor)
        .list();
  }

  public Optional<Doctor> doctor(long id) {
    return jdbc.sql("SELECT " + DOCTOR_COLUMNS + " FROM doctors WHERE id = :id")
        .param("id", id)
        .query(ClinicalStore::doctor)
        .optional();
  }

  public boolean loginLinkedElsewhere(long userId, Long exceptDoctorId) {
    return jdbc.sql(
                "SELECT COUNT(*) FROM doctors WHERE user_id = :u"
                    + " AND (:except IS NULL OR id <> :except)")
            .param("u", userId)
            .param("except", exceptDoctorId)
            .query(Long.class)
            .single()
        > 0;
  }

  public long insertDoctor(
      DoctorFields f, long feeNew, long feeRevisit, long ipVisit, LocalDateTime at, long by) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO doctors (user_id, department_id, name, qualification, registration_no,
              room, phone, fee_new_tariff_id, fee_revisit_tariff_id, ip_visit_tariff_id, active,
              updated_at, updated_by)
            VALUES (:user, :dept, :name, :qual, :reg, :room, :phone, :fn, :fr, :fi, :active, :at,
              :by)
            """)
        .param("user", f.userId())
        .param("dept", f.departmentId())
        .param("name", f.name())
        .param("qual", f.qualification())
        .param("reg", f.registrationNo())
        .param("room", f.room())
        .param("phone", f.phone())
        .param("fn", feeNew)
        .param("fr", feeRevisit)
        .param("fi", ipVisit)
        .param("active", f.active())
        .param("at", at)
        .param("by", by)
        .update(key, "id");
    return java.util.Objects.requireNonNull(key.getKey()).longValue();
  }

  public boolean updateDoctor(long id, int version, DoctorFields f, LocalDateTime at, long by) {
    return jdbc.sql(
                """
                UPDATE doctors SET user_id = :user, department_id = :dept, name = :name,
                  qualification = :qual, registration_no = :reg, room = :room, phone = :phone,
                  active = :active, updated_at = :at, updated_by = :by, version = version + 1
                WHERE id = :id AND version = :version
                """)
            .param("user", f.userId())
            .param("dept", f.departmentId())
            .param("name", f.name())
            .param("qual", f.qualification())
            .param("reg", f.registrationNo())
            .param("room", f.room())
            .param("phone", f.phone())
            .param("active", f.active())
            .param("at", at)
            .param("by", by)
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  public Map<Long, List<Schedule>> schedules() {
    Map<Long, List<Schedule>> all = new LinkedHashMap<>();
    jdbc.sql(
            "SELECT doctor_id, weekday, start_time, end_time FROM doctor_schedules"
                + " ORDER BY doctor_id, weekday")
        .query(
            rs -> {
              all.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                  .add(
                      new Schedule(
                          rs.getInt(2),
                          rs.getObject(3, LocalTime.class),
                          rs.getObject(4, LocalTime.class)));
            });
    return all;
  }

  public void replaceSchedule(long doctorId, List<Schedule> days) {
    jdbc.sql("DELETE FROM doctor_schedules WHERE doctor_id = :d").param("d", doctorId).update();
    for (Schedule s : days) {
      jdbc.sql(
              """
              INSERT INTO doctor_schedules (doctor_id, weekday, start_time, end_time)
              VALUES (:d, :w, :s, :e)
              """)
          .param("d", doctorId)
          .param("w", s.weekday())
          .param("s", s.start())
          .param("e", s.end())
          .update();
    }
  }

  // ---- bed categories, wards, beds

  public List<BedCategory> bedCategories() {
    return jdbc.sql(
            """
            SELECT code, label, bed_tariff_id, nursing_tariff_id, suggested_advance
            FROM bed_categories ORDER BY sort_order
            """)
        .query(
            (rs, n) ->
                new BedCategory(
                    rs.getString(1),
                    rs.getString(2),
                    rs.getObject(3, Long.class),
                    rs.getObject(4, Long.class),
                    rs.getBigDecimal(5)))
        .list();
  }

  /** Locks the category rows so two owners saving rates at once cannot both add a tariff row. */
  public List<BedCategory> bedCategoriesForUpdate() {
    return jdbc.sql(
            """
            SELECT code, label, bed_tariff_id, nursing_tariff_id, suggested_advance
            FROM bed_categories ORDER BY sort_order FOR UPDATE
            """)
        .query(
            (rs, n) ->
                new BedCategory(
                    rs.getString(1),
                    rs.getString(2),
                    rs.getObject(3, Long.class),
                    rs.getObject(4, Long.class),
                    rs.getBigDecimal(5)))
        .list();
  }

  public void setBedCategory(
      String code, Long bedTariffId, Long nursingTariffId, BigDecimal advance) {
    jdbc.sql(
            """
            UPDATE bed_categories SET bed_tariff_id = :bed, nursing_tariff_id = :nursing,
              suggested_advance = :advance
            WHERE code = :code
            """)
        .param("bed", bedTariffId)
        .param("nursing", nursingTariffId)
        .param("advance", advance)
        .param("code", code)
        .update();
  }

  public List<Ward> wards() {
    return jdbc.sql(
            "SELECT id, code, name, category, floor, active, version FROM wards ORDER BY code")
        .query(ClinicalStore::ward)
        .list();
  }

  public Optional<Ward> ward(long id) {
    return jdbc.sql(
            "SELECT id, code, name, category, floor, active, version FROM wards WHERE id = :id")
        .param("id", id)
        .query(ClinicalStore::ward)
        .optional();
  }

  public boolean wardCodeTaken(String code) {
    return jdbc.sql("SELECT COUNT(*) FROM wards WHERE code = :c")
            .param("c", code)
            .query(Long.class)
            .single()
        > 0;
  }

  public long insertWard(
      String code, String name, String category, String floor, LocalDateTime at, long by) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO wards (code, name, category, floor, updated_at, updated_by)
            VALUES (:code, :name, :cat, :floor, :at, :by)
            """)
        .param("code", code)
        .param("name", name)
        .param("cat", category)
        .param("floor", floor)
        .param("at", at)
        .param("by", by)
        .update(key, "id");
    return java.util.Objects.requireNonNull(key.getKey()).longValue();
  }

  public boolean updateWard(
      long id,
      int version,
      String name,
      String category,
      String floor,
      boolean active,
      LocalDateTime at,
      long by) {
    return jdbc.sql(
                """
                UPDATE wards SET name = :name, category = :cat, floor = :floor, active = :active,
                  updated_at = :at, updated_by = :by, version = version + 1
                WHERE id = :id AND version = :version
                """)
            .param("name", name)
            .param("cat", category)
            .param("floor", floor)
            .param("active", active)
            .param("at", at)
            .param("by", by)
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  public boolean categoryExists(String code) {
    return jdbc.sql("SELECT COUNT(*) FROM bed_categories WHERE code = :c")
            .param("c", code)
            .query(Long.class)
            .single()
        > 0;
  }

  public List<Bed> beds() {
    return jdbc.sql("SELECT id, ward_id, code, active FROM beds ORDER BY code")
        .query((rs, n) -> new Bed(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getBoolean(4)))
        .list();
  }

  public Optional<Bed> bed(long id) {
    return jdbc.sql("SELECT id, ward_id, code, active FROM beds WHERE id = :id")
        .param("id", id)
        .query((rs, n) -> new Bed(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getBoolean(4)))
        .optional();
  }

  public long activeBedsIn(long wardId) {
    return jdbc.sql("SELECT COUNT(*) FROM beds WHERE ward_id = :w AND active = TRUE")
        .param("w", wardId)
        .query(Long.class)
        .single();
  }

  public boolean bedCodeTaken(String code) {
    return jdbc.sql("SELECT COUNT(*) FROM beds WHERE code = :c")
            .param("c", code)
            .query(Long.class)
            .single()
        > 0;
  }

  public long insertBed(long wardId, String code, LocalDateTime at, long by) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            """
            INSERT INTO beds (ward_id, code, updated_at, updated_by)
            VALUES (:w, :code, :at, :by)
            """)
        .param("w", wardId)
        .param("code", code)
        .param("at", at)
        .param("by", by)
        .update(key, "id");
    return java.util.Objects.requireNonNull(key.getKey()).longValue();
  }

  public void setBedActive(long id, boolean active, LocalDateTime at, long by) {
    jdbc.sql("UPDATE beds SET active = :a, updated_at = :at, updated_by = :by WHERE id = :id")
        .param("a", active)
        .param("at", at)
        .param("by", by)
        .param("id", id)
        .update();
  }

  private static Department department(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    return new Department(
        rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getInt(5));
  }

  private static Doctor doctor(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    return new Doctor(
        rs.getLong("id"),
        rs.getObject("user_id", Long.class),
        rs.getLong("department_id"),
        rs.getString("name"),
        rs.getString("qualification"),
        rs.getString("registration_no"),
        rs.getString("room"),
        rs.getString("phone"),
        rs.getLong("fee_new_tariff_id"),
        rs.getLong("fee_revisit_tariff_id"),
        rs.getLong("ip_visit_tariff_id"),
        rs.getBoolean("active"),
        rs.getInt("version"));
  }

  private static Ward ward(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    return new Ward(
        rs.getLong(1),
        rs.getString(2),
        rs.getString(3),
        rs.getString(4),
        rs.getString(5),
        rs.getBoolean(6),
        rs.getInt(7));
  }
}
