package com.nallam.hms.platform.user;

import com.nallam.hms.platform.config.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Locale;
import java.util.Objects;

/**
 * A role: a name and a set of responsibilities, made by the Super Admin (D-027). Its
 * responsibilities are rows in role_permissions; the locked Super Admin role holds them all.
 */
@Entity
@Table(name = "roles")
public class Role extends AuditedEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, updatable = false)
  private String code;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false)
  private String description;

  @Column(name = "name_key", nullable = false)
  private String nameKey;

  @Column(nullable = false)
  private boolean active = true;

  @Column(name = "needs_two_step", nullable = false)
  private boolean needsTwoStep;

  @Column(nullable = false, updatable = false)
  private boolean locked;

  protected Role() {}

  public static Role create(String code, String name, String description, boolean needsTwoStep) {
    Role role = new Role();
    role.code = Objects.requireNonNull(code);
    role.rename(name, description);
    role.needsTwoStep = needsTwoStep;
    return role;
  }

  /** "Pharmacy", " pharmacy" and "PHARMACY" are one name (R-2). */
  public static String nameKeyOf(String name) {
    return name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
  }

  public void rename(String newName, String newDescription) {
    this.name = Objects.requireNonNull(newName).strip().replaceAll("\\s+", " ");
    this.nameKey = nameKeyOf(newName);
    this.description = Objects.requireNonNull(newDescription).strip();
  }

  public void setNeedsTwoStep(boolean needsTwoStep) {
    this.needsTwoStep = needsTwoStep;
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  public Long getId() {
    return id;
  }

  public String getCode() {
    return code;
  }

  public String getName() {
    return name;
  }

  public String getDescription() {
    return description;
  }

  public boolean isActive() {
    return active;
  }

  public boolean isNeedsTwoStep() {
    return needsTwoStep;
  }

  /** The Super Admin role: every responsibility, never edited or switched off (R-1). */
  public boolean isLocked() {
    return locked;
  }
}
