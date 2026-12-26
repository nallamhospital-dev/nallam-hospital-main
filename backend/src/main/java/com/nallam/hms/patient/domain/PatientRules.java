package com.nallam.hms.patient.domain;

import java.time.LocalDate;
import java.time.Period;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** The pure registration rules of K04 §1–2; no database, so every case is unit-tested. */
public final class PatientRules {

  public static final Pattern MOBILE = Pattern.compile("[6-9]\\d{9}");
  public static final Pattern PHONE = Pattern.compile("\\d{10}");
  public static final Pattern PINCODE = Pattern.compile("\\d{6}");
  public static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}");
  public static final Set<String> BLOOD_GROUPS =
      Set.of("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-");
  public static final int MAX_AGE = 120;

  private PatientRules() {}

  /** " ravi kumar " → "ravi kumar": one space between words, none at the ends. */
  public static String cleanName(String name) {
    return name == null ? "" : name.strip().replaceAll("\\s+", " ");
  }

  /** The form compared for search and the duplicate check. */
  public static String nameKey(String name) {
    return cleanName(name).toLowerCase(Locale.ROOT);
  }

  /** The DOB stored, and whether it is only an estimate from a stated age. */
  public record BirthDate(LocalDate dob, boolean estimated) {}

  /**
   * DOB wins when both are given. Age only → 1 January of (this year − age), marked estimated (K04
   * §1). Null when neither is valid; the caller reports which.
   */
  public static BirthDate birthDate(LocalDate dob, Integer age, LocalDate today) {
    if (dob != null) {
      return dob.isAfter(today) || ageOn(dob, today) > MAX_AGE ? null : new BirthDate(dob, false);
    }
    if (age == null || age < 0 || age > MAX_AGE) {
      return null;
    }
    return new BirthDate(LocalDate.of(today.getYear() - age, 1, 1), true);
  }

  public static int ageOn(LocalDate dob, LocalDate today) {
    return Period.between(dob, today).getYears();
  }

  /**
   * The age as people say it. Under one year is told in months or days, because "0 years" says
   * nothing about a baby; an estimated birth date is too rough for that.
   */
  public static String ageText(LocalDate dob, boolean estimated, LocalDate today) {
    Period age = Period.between(dob, today);
    if (age.getYears() > 0) {
      return age.getYears() + "y";
    }
    if (estimated) {
      return "under 1 year";
    }
    return age.getMonths() > 0 ? count(age.getMonths(), "month") : count(age.getDays(), "day");
  }

  private static String count(int n, String unit) {
    return n + " " + unit + (n == 1 ? "" : "s");
  }

  /** K04 §2: same mobile, or same name with age within one year. */
  public static boolean sameAgeRoughly(LocalDate a, LocalDate b, LocalDate today) {
    return Math.abs(ageOn(a, today) - ageOn(b, today)) <= 1;
  }

  /** Keeps only the digits; "+91 98765 43210" → "9876543210". */
  public static String digits(String phone) {
    if (phone == null) {
      return "";
    }
    String d = phone.replaceAll("\\D", "");
    return d.length() == 12 && d.startsWith("91") ? d.substring(2) : d;
  }
}
