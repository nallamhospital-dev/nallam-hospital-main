package com.nallam.hms.platform.user;

import com.nallam.hms.platform.config.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * A staff account (docs/ai/07 "Account fields"). Its sign-in state changes only through the methods
 * below, which keep status, counters and lock time consistent.
 */
@Entity
@Table(name = "users")
public class UserAccount extends AuditedEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, updatable = false)
  private String username;

  @Column(name = "full_name", nullable = false)
  private String fullName;

  @ManyToOne(fetch = FetchType.EAGER, optional = false)
  @JoinColumn(name = "role_id", nullable = false)
  private Role role;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private UserStatus status;

  @Column(name = "password_hash", nullable = false)
  private String passwordHash;

  @Column(name = "password_changed_at", nullable = false)
  private Instant passwordChangedAt;

  @Column(name = "must_change_password", nullable = false)
  private boolean mustChangePassword;

  @Column(name = "failed_count", nullable = false)
  private int failedCount;

  @Column(name = "lock_count", nullable = false)
  private int lockCount;

  @Column(name = "locked_until")
  private Instant lockedUntil;

  @Column(name = "mfa_secret_enc")
  private byte[] mfaSecretEnc;

  @Column(name = "mfa_enabled_at")
  private Instant mfaEnabledAt;

  @Column(name = "mfa_last_step")
  private Long mfaLastStep;

  @Column(name = "last_login_at")
  private Instant lastLoginAt;

  @Column(name = "last_login_ip")
  private String lastLoginIp;

  @Column private String designation;

  @Column private String phone;

  @Column private String qualification;

  @Column(name = "council_reg_no")
  private String councilRegNo;

  @Column(nullable = false)
  private boolean signatory;

  /** The signature image printed on reports this person signs (files.id). */
  @Column(name = "signature_file_id")
  private Long signatureFileId;

  @Enumerated(EnumType.STRING)
  @Column(name = "ui_theme", nullable = false)
  private UiTheme uiTheme = UiTheme.LIGHT;

  @Column(name = "ui_sidebar_collapsed", nullable = false)
  private boolean uiSidebarCollapsed;

  protected UserAccount() {}

  /** A new account with a temporary password that must be changed at first sign-in. */
  public static UserAccount create(
      String username, String fullName, Role role, String passwordHash, Instant now) {
    UserAccount user = new UserAccount();
    user.username = Objects.requireNonNull(username);
    user.fullName = Objects.requireNonNull(fullName);
    user.role = Objects.requireNonNull(role);
    user.status = UserStatus.ACTIVE;
    user.passwordHash = Objects.requireNonNull(passwordHash);
    user.passwordChangedAt = now;
    user.mustChangePassword = true;
    return user;
  }

  /** Locked now: status LOCKED and the lock time still ahead. An expired lock counts as open. */
  public boolean isLockedAt(Instant now) {
    return status == UserStatus.LOCKED && lockedUntil != null && lockedUntil.isAfter(now);
  }

  /**
   * Counts one wrong password or code. Returns the lock end time when this attempt locks the
   * account (P-3), otherwise null.
   */
  public Instant recordFailedAttempt(Lockout lockout, Instant now) {
    failedCount++;
    if (failedCount < lockout.attempts()) {
      return null;
    }
    lockCount++;
    failedCount = 0;
    status = UserStatus.LOCKED;
    lockedUntil = now.plus(lockout.durationOfLock(lockCount));
    return lockedUntil;
  }

  /** A full sign-in: counters cleared, an expired lock lifted. */
  public void recordSignIn(Instant now, String ip) {
    failedCount = 0;
    lockCount = 0;
    lockedUntil = null;
    if (status == UserStatus.LOCKED) {
      status = UserStatus.ACTIVE;
    }
    lastLoginAt = now;
    lastLoginIp = ip;
  }

  public void changePassword(String newHash, Instant now) {
    passwordHash = Objects.requireNonNull(newHash);
    passwordChangedAt = now;
    mustChangePassword = false;
  }

  /** After an administrator reset or first creation: the next sign-in must choose a new one. */
  public void requirePasswordChange() {
    mustChangePassword = true;
  }

  public void enableMfa(byte[] encryptedSecret, long usedStep, Instant now) {
    mfaSecretEnc = encryptedSecret.clone();
    mfaEnabledAt = now;
    mfaLastStep = usedStep;
  }

  public void markTotpStepUsed(long step) {
    mfaLastStep = step;
  }

  /** The details an administrator keeps on the User Accounts screen (§4.4). */
  public void updateDetails(
      String fullName,
      String phone,
      String designation,
      String qualification,
      String councilRegNo,
      boolean signatory) {
    this.fullName = Objects.requireNonNull(fullName);
    this.phone = phone;
    this.designation = designation;
    this.qualification = qualification;
    this.councilRegNo = councilRegNo;
    this.signatory = signatory;
  }

  public void changeRole(Role newRole) {
    this.role = Objects.requireNonNull(newRole);
  }

  /** Never deleted: past bills and audit rows keep pointing at the account. */
  public void disable() {
    status = UserStatus.DISABLED;
  }

  public void enable() {
    status = UserStatus.ACTIVE;
    clearLock();
  }

  public void unlock() {
    if (status == UserStatus.LOCKED) {
      status = UserStatus.ACTIVE;
    }
    clearLock();
  }

  private void clearLock() {
    failedCount = 0;
    lockCount = 0;
    lockedUntil = null;
  }

  /** The phone was lost or replaced: the next sign-in sets two-step up again. */
  public void resetTwoStep() {
    mfaSecretEnc = null;
    mfaEnabledAt = null;
    mfaLastStep = null;
  }

  public void savePreferences(UiTheme theme, boolean sidebarCollapsed) {
    this.uiTheme = Objects.requireNonNull(theme);
    this.uiSidebarCollapsed = sidebarCollapsed;
  }

  public UiTheme getUiTheme() {
    return uiTheme;
  }

  public boolean isUiSidebarCollapsed() {
    return uiSidebarCollapsed;
  }

  public String getPhone() {
    return phone;
  }

  public String getQualification() {
    return qualification;
  }

  public String getCouncilRegNo() {
    return councilRegNo;
  }

  public boolean isSignatory() {
    return signatory;
  }

  public Long getSignatureFileId() {
    return signatureFileId;
  }

  public void setSignatureFileId(Long fileId) {
    this.signatureFileId = fileId;
  }

  public boolean isMfaEnabled() {
    return mfaEnabledAt != null && mfaSecretEnc != null;
  }

  public Long getId() {
    return id;
  }

  public String getUsername() {
    return username;
  }

  public String getFullName() {
    return fullName;
  }

  public Role getRole() {
    return role;
  }

  public UserStatus getStatus() {
    return status;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public boolean isMustChangePassword() {
    return mustChangePassword;
  }

  public int getFailedCount() {
    return failedCount;
  }

  public int getLockCount() {
    return lockCount;
  }

  public Instant getLockedUntil() {
    return lockedUntil;
  }

  public byte[] getMfaSecretEnc() {
    return mfaSecretEnc == null ? null : mfaSecretEnc.clone();
  }

  public Long getMfaLastStep() {
    return mfaLastStep;
  }

  public Instant getLastLoginAt() {
    return lastLoginAt;
  }

  public String getLastLoginIp() {
    return lastLoginIp;
  }

  public String getDesignation() {
    return designation;
  }
}
