package com.nallam.hms.patient.infrastructure;

import com.nallam.hms.patient.api.PatientInput;
import com.nallam.hms.patient.application.PatientRow;
import com.nallam.hms.patient.domain.PatientRules;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for the patients table; the only class that touches it. */
@Repository
public class PatientStore {

  /** Every column the profile shows, read in one row. */
  public record Stored(
      long id,
      String uhid,
      String fullName,
      String gender,
      LocalDate dob,
      boolean dobEstimated,
      String mobile,
      String altMobile,
      String email,
      String address,
      String city,
      String pincode,
      String guardianName,
      String bloodGroup,
      String allergies,
      boolean whatsappConsent,
      String registrationFeeStatus,
      LocalDateTime registeredAt,
      long registeredBy,
      int version) {}

  public record Page(List<PatientRow> rows, long total) {}

  public record Summary(long total, long today, long withAllergies) {}

  private static final String LIST_COLUMNS =
      "id, uhid, full_name, gender, dob, dob_estimated, mobile, address, city, allergies, registered_at";

  private final JdbcClient jdbc;
  private final Clock clock;

  PatientStore(JdbcClient jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  public long insert(
      String uhid,
      PatientInput in,
      LocalDate dob,
      boolean estimated,
      String feeStatus,
      LocalDateTime at,
      long by) {
    KeyHolder key = new GeneratedKeyHolder();
    bind(
            jdbc.sql(
                """
                INSERT INTO patients (uhid, full_name, name_key, gender, dob, dob_estimated, mobile,
                  alt_mobile, email, address, city, pincode, guardian_name, blood_group, allergies,
                  whatsapp_consent, registration_fee_status, registered_at, registered_by,
                  updated_at, updated_by)
                VALUES (:uhid, :name, :key, :gender, :dob, :est, :mobile, :alt, :email, :address,
                  :city, :pincode, :guardian, :blood, :allergies, :wa, :fee, :at, :by, :at, :by)
                """),
            in,
            dob,
            estimated)
        .param("uhid", uhid)
        .param("fee", feeStatus)
        .param("at", at)
        .param("by", by)
        .update(key, "id");
    return key.getKeyAs(Number.class).longValue();
  }

  /**
   * DUE → PAID, at most once in a patient's life; false when no fee is due. The version moves on so
   * an edit form opened before the payment does not hide it.
   */
  public boolean markRegistrationFeePaid(long id) {
    return jdbc.sql(
                "UPDATE patients SET registration_fee_status = 'PAID', version = version + 1"
                    + " WHERE id = :id AND registration_fee_status = 'DUE'")
            .param("id", id)
            .update()
        == 1;
  }

  /** False when the version moved on (someone else saved first). */
  public boolean update(
      long id, int version, PatientInput in, LocalDate dob, boolean estimated, long by) {
    return bind(
                jdbc.sql(
                    """
                    UPDATE patients SET full_name = :name, name_key = :key, gender = :gender,
                      dob = :dob, dob_estimated = :est, mobile = :mobile, alt_mobile = :alt,
                      email = :email, address = :address, city = :city, pincode = :pincode,
                      guardian_name = :guardian, blood_group = :blood, allergies = :allergies,
                      whatsapp_consent = :wa, updated_at = CURRENT_TIMESTAMP(3), updated_by = :by,
                      version = version + 1
                    WHERE id = :id AND version = :version
                    """),
                in,
                dob,
                estimated)
            .param("by", by)
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  private static JdbcClient.StatementSpec bind(
      JdbcClient.StatementSpec spec, PatientInput in, LocalDate dob, boolean estimated) {
    return spec.param("name", PatientRules.cleanName(in.fullName()))
        .param("key", PatientRules.nameKey(in.fullName()))
        .param("gender", in.gender().name())
        .param("dob", dob)
        .param("est", estimated)
        .param("mobile", PatientRules.digits(in.mobile()))
        .param("alt", blankToNull(PatientRules.digits(in.altMobile())))
        .param("email", blankToNull(in.email()))
        .param("address", blankToNull(in.address()))
        .param("city", blankToNull(in.city()))
        .param("pincode", blankToNull(in.pincode()))
        .param("guardian", blankToNull(PatientRules.cleanName(in.guardianName())))
        .param("blood", blankToNull(in.bloodGroup()))
        .param("allergies", blankToNull(in.allergies()))
        .param("wa", in.whatsappConsent());
  }

  public Optional<Stored> find(long id) {
    return jdbc.sql("SELECT * FROM patients WHERE id = :id")
        .param("id", id)
        .query(PatientStore::stored)
        .optional();
  }

  public Optional<Stored> findByUhid(String uhid) {
    return jdbc.sql("SELECT * FROM patients WHERE uhid = :uhid")
        .param("uhid", uhid.strip().toUpperCase(Locale.ROOT))
        .query(PatientStore::stored)
        .optional();
  }

  /**
   * The demo's sortable columns. Only these names reach SQL; the id breaks ties in the same
   * direction so that a page never repeats or skips a row. A higher age is an earlier birth date.
   */
  private static final Map<String, String> SORT_COLUMNS =
      Map.of(
          "uhid", "uhid",
          "name", "name_key",
          "age", "dob",
          "mobile", "mobile",
          "area", "address",
          "registered", "registered_at");

  static String orderBy(String sort) {
    String[] parts = sort == null ? new String[0] : sort.split(",", 2);
    String column = parts.length == 2 ? SORT_COLUMNS.get(parts[0]) : null;
    if (column == null || !("asc".equals(parts[1]) || "desc".equals(parts[1]))) {
      return "registered_at DESC, id DESC";
    }
    boolean ascending = "asc".equals(parts[1]) != "age".equals(parts[0]);
    String dir = ascending ? "ASC" : "DESC";
    return column + " " + dir + ", id " + dir;
  }

  /**
   * One box for name, Patient ID or mobile (K04 §4). Names match from the start of any word; digits
   * match anywhere in the mobile or the Patient ID.
   */
  public Page search(String q, String gender, int page, int size, String sort) {
    List<String> where = new ArrayList<>();
    Map<String, Object> params = new LinkedHashMap<>();
    String text = q == null ? "" : q.strip();
    String digits = text.replaceAll("\\D", "");
    if (text.toUpperCase(Locale.ROOT).startsWith("NH-")) {
      where.add("uhid LIKE :uhid");
      params.put("uhid", like(text.toUpperCase(Locale.ROOT)) + "%");
    } else if (!text.isEmpty() && digits.length() == text.replaceAll("[\\s+-]", "").length()) {
      where.add("(mobile LIKE :d OR alt_mobile LIKE :d OR uhid LIKE :d)");
      params.put("d", "%" + like(PatientRules.digits(text)) + "%");
    } else if (!text.isEmpty()) {
      String key = like(PatientRules.nameKey(text));
      where.add("(name_key LIKE :start OR name_key LIKE :word)");
      params.put("start", key + "%");
      params.put("word", "% " + key + "%");
    }
    if (gender != null && !gender.isBlank()) {
      where.add("gender = :gender");
      params.put("gender", gender);
    }
    String clause = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
    JdbcClient.StatementSpec count = jdbc.sql("SELECT COUNT(*) FROM patients" + clause);
    params.forEach(count::param);
    long total = count.query(Long.class).single();
    JdbcClient.StatementSpec rows =
        jdbc.sql(
            "SELECT "
                + LIST_COLUMNS
                + " FROM patients"
                + clause
                + " ORDER BY "
                + orderBy(sort)
                + " LIMIT :limit OFFSET :offset");
    params.forEach(rows::param);
    return new Page(
        rows.param("limit", size).param("offset", (long) page * size).query(this::row).list(),
        total);
  }

  /** K04 §2 candidates: same mobile or same name; the caller checks the age. */
  public List<PatientRow> sameMobileOrName(String mobile, String nameKey) {
    return jdbc.sql(
            "SELECT "
                + LIST_COLUMNS
                + " FROM patients WHERE mobile = :m OR name_key = :n ORDER BY id DESC LIMIT 20")
        .param("m", mobile)
        .param("n", nameKey)
        .query(this::row)
        .list();
  }

  public Summary summary(LocalDate today) {
    return jdbc.sql(
            "SELECT COUNT(*), COALESCE(SUM(registered_at >= :today), 0),"
                + " COALESCE(SUM(allergies IS NOT NULL AND allergies <> ''), 0) FROM patients")
        .param("today", today.atStartOfDay())
        .query((rs, n) -> new Summary(rs.getLong(1), rs.getLong(2), rs.getLong(3)))
        .single();
  }

  private PatientRow row(ResultSet rs, int n) throws SQLException {
    LocalDate dob = rs.getObject("dob", LocalDate.class);
    return new PatientRow(
        rs.getLong("id"),
        rs.getString("uhid"),
        rs.getString("full_name"),
        rs.getString("gender"),
        PatientRules.ageOn(dob, LocalDate.now(clock)),
        PatientRules.ageText(dob, rs.getBoolean("dob_estimated"), LocalDate.now(clock)),
        rs.getString("mobile"),
        rs.getString("address"),
        rs.getString("city"),
        rs.getString("allergies"),
        dob,
        rs.getObject("registered_at", LocalDateTime.class));
  }

  private static Stored stored(ResultSet rs, int n) throws SQLException {
    return new Stored(
        rs.getLong("id"),
        rs.getString("uhid"),
        rs.getString("full_name"),
        rs.getString("gender"),
        rs.getObject("dob", LocalDate.class),
        rs.getBoolean("dob_estimated"),
        rs.getString("mobile"),
        rs.getString("alt_mobile"),
        rs.getString("email"),
        rs.getString("address"),
        rs.getString("city"),
        rs.getString("pincode"),
        rs.getString("guardian_name"),
        rs.getString("blood_group"),
        rs.getString("allergies"),
        rs.getBoolean("whatsapp_consent"),
        rs.getString("registration_fee_status"),
        rs.getObject("registered_at", LocalDateTime.class),
        rs.getLong("registered_by"),
        rs.getInt("version"));
  }

  /** Typed % and _ are searched for literally. */
  private static String like(String value) {
    return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }
}
