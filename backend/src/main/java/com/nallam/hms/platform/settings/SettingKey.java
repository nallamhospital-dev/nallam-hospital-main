package com.nallam.hms.platform.settings;

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Every setting the Owner changes on the Settings screen (K15 §1, 01-platform §16): key, type,
 * limits and who may see it. The database holds the values; code never hard-codes them.
 */
public enum SettingKey {
  HOSPITAL_NAME("hospital.name", Section.HOSPITAL, Type.TEXT, 100, true, true, null),
  HOSPITAL_TAGLINE("hospital.tagline", Section.HOSPITAL, Type.TEXT, 120, false, true, null),
  HOSPITAL_CITY("hospital.city", Section.HOSPITAL, Type.TEXT, 100, false, true, null),
  HOSPITAL_BANNER_TITLE("hospital.bannerTitle", Section.HOSPITAL, Type.TEXT, 80, false, true, null),
  HOSPITAL_BANNER_SUBTITLE(
      "hospital.bannerSubtitle", Section.HOSPITAL, Type.TEXT, 255, false, true, null),
  HOSPITAL_ADDRESS("hospital.address", Section.HOSPITAL, Type.TEXT, 255, false, false, null),
  HOSPITAL_PHONE(
      "hospital.phone",
      Section.HOSPITAL,
      Type.TEXT,
      20,
      false,
      false,
      Pattern.compile("^[+0-9 ()-]*$")),
  HOSPITAL_GSTIN(
      "hospital.gstin",
      Section.HOSPITAL,
      Type.TEXT,
      15,
      false,
      false,
      Pattern.compile("^([0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z])?$")),
  HOSPITAL_DRUG_LICENCE(
      "hospital.drugLicence", Section.HOSPITAL, Type.TEXT, 100, false, false, null),
  HOSPITAL_ESTABLISHMENT_REG_NO(
      "hospital.establishmentRegNo", Section.HOSPITAL, Type.TEXT, 60, false, false, null),
  NETWORK_RESTRICT_STAFF(
      "network.restrictStaff", Section.NETWORK, Type.BOOLEAN, 0, true, false, null),
  NETWORK_OWNER_ANYWHERE(
      "network.ownerAnywhere", Section.NETWORK, Type.BOOLEAN, 0, true, false, null),
  WORKSTATIONS_ENFORCE("workstations.enforce", Section.NETWORK, Type.BOOLEAN, 0, true, false, null),
  LAB_SIGNATORY_ONLY("lab.signatoryOnly", Section.LAB, Type.BOOLEAN, 0, true, false, null),
  LAB_SECOND_PERSON(
      "lab.secondPersonVerification", Section.LAB, Type.BOOLEAN, 0, true, false, null),
  LAB_CRITICAL_CALL("lab.criticalCallRequired", Section.LAB, Type.BOOLEAN, 0, true, false, null),
  LAB_PAY_BEFORE_HANDOVER("lab.payBeforeHandover", Section.LAB, Type.BOOLEAN, 0, true, false, null),
  LAB_ESCALATE_MINS(
      "lab.criticalEscalateMins",
      Section.LAB,
      Type.TEXT,
      3,
      true,
      false,
      Pattern.compile("^[1-9][0-9]{0,2}$")),
  LAB_NOTIFY_HOURS(
      "lab.notifyWithinHours",
      Section.LAB,
      Type.TEXT,
      3,
      true,
      false,
      Pattern.compile("^[1-9][0-9]{0,2}$")),
  LAB_KIT_TOLERANCE(
      "lab.kitVarianceTolerance",
      Section.LAB,
      Type.TEXT,
      3,
      true,
      false,
      Pattern.compile("^[0-9]{1,3}$")),
  LAB_MSG_READY(
      "lab.msgReady", Section.LAB, Type.TEXT, 500, true, false, Pattern.compile("(?s).*\\{sid}.*")),
  LAB_MSG_AMENDED(
      "lab.msgAmended",
      Section.LAB,
      Type.TEXT,
      500,
      true,
      false,
      Pattern.compile("(?s).*\\{sid}.*")),
  LAB_MSG_DOCTOR(
      "lab.msgDoctor",
      Section.LAB,
      Type.TEXT,
      500,
      true,
      false,
      Pattern.compile("(?s).*\\{sid}.*")),
  LAB_MSG_DOCTOR_AMENDED(
      "lab.msgDoctorAmended",
      Section.LAB,
      Type.TEXT,
      500,
      true,
      false,
      Pattern.compile("(?s).*\\{sid}.*")),
  LAB_MSG_RECOLLECT(
      "lab.msgRecollect",
      Section.LAB,
      Type.TEXT,
      500,
      true,
      false,
      Pattern.compile("(?s).*\\{sid}.*")),
  LAB_KEEP_DAYS(
      "lab.reportKeepDays",
      Section.LAB,
      Type.TEXT,
      3,
      true,
      false,
      Pattern.compile("^[1-9][0-9]{0,2}$"));

  public enum Section {
    HOSPITAL,
    NETWORK,
    LAB
  }

  public enum Type {
    TEXT,
    BOOLEAN
  }

  private final String key;
  private final Section section;
  private final Type type;
  private final int maxLength;
  private final boolean required;
  private final boolean branding;
  private final Pattern pattern;

  SettingKey(
      String key,
      Section section,
      Type type,
      int maxLength,
      boolean required,
      boolean branding,
      Pattern pattern) {
    this.key = key;
    this.section = section;
    this.type = type;
    this.maxLength = maxLength;
    this.required = required;
    this.branding = branding;
    this.pattern = pattern;
  }

  public String key() {
    return key;
  }

  public Section section() {
    return section;
  }

  public Type type() {
    return type;
  }

  /** Shown before sign-in (the sign-in page and the frame), so never anything private. */
  public boolean isBranding() {
    return branding;
  }

  public static Optional<SettingKey> of(String key) {
    return Arrays.stream(values()).filter(k -> k.key.equals(key)).findFirst();
  }

  /** The cleaned value, or empty when it breaks this setting's limits. */
  public Optional<String> clean(String raw) {
    if (raw == null) {
      return Optional.empty();
    }
    if (type == Type.BOOLEAN) {
      return "true".equals(raw) || "false".equals(raw) ? Optional.of(raw) : Optional.empty();
    }
    String value = raw.strip().replaceAll("\\s+", " ");
    if (key.equals("hospital.gstin")) {
      value = value.toUpperCase(java.util.Locale.ROOT);
    }
    if ((required && value.isEmpty())
        || value.length() > maxLength
        || (pattern != null && !pattern.matcher(value).matches())) {
      return Optional.empty();
    }
    return Optional.of(value);
  }
}
