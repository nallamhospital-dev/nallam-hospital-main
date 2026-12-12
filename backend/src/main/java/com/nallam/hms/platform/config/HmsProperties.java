package com.nallam.hms.platform.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.ZoneId;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Server-level settings read from environment variables (docs/ai/12). The app refuses to start when
 * a required value is missing. Business settings the hospital may change live in the settings table
 * instead.
 */
@Validated
@ConfigurationProperties("hms")
public record HmsProperties(
    @NotNull ZoneId timezone,
    @NotBlank String baseUrl,
    @NotNull @Valid Security security,
    @NotNull @Valid Files files,
    @NotNull @Valid Bootstrap bootstrap) {

  /**
   * @param mfaEncryptionKey base64 of 32 random bytes (MFA_ENCRYPTION_KEY, D-022)
   * @param trustedProxies CIDRs of our own reverse proxy (TRUSTED_PROXY_CIDR); only these may say
   *     who the client is
   * @param deviceCookieName cookie that holds a registered workstation's secret
   */
  public record Security(
      boolean apiDocsPublic,
      @NotBlank String mfaEncryptionKey,
      @DefaultValue List<String> trustedProxies,
      @DefaultValue("HMS_DEVICE") @NotBlank String deviceCookieName) {}

  /**
   * Where uploaded files live (D-031): {@code local} keeps them in FILE_STORAGE_PATH, outside the
   * web root; {@code s3} keeps them in a private S3-compatible bucket (S3_*).
   */
  public record Files(
      @DefaultValue("local") @NotBlank String storage,
      String storagePath,
      String s3Bucket,
      String s3Endpoint,
      @DefaultValue("auto") String s3Region,
      String s3AccessKeyId,
      String s3SecretAccessKey) {}

  /** The first Super Admin, created on first start when no account exists (01-platform §4.3). */
  public record Bootstrap(
      @DefaultValue("owner") @NotBlank String superAdminUsername, String superAdminPassword) {}
}
