package com.nallam.hms.platform.mfa;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Time-based one-time codes, RFC 6238 with the settings every authenticator app uses: HMAC-SHA1, 6
 * digits, 30-second steps. Written in-house (D-022) and proved with the RFC's test vectors.
 */
public final class Totp {

  public static final int DIGITS = 6;
  public static final long STEP_SECONDS = 30;
  // One step either side absorbs a phone clock that is up to 30 seconds off (01-platform §11).
  private static final int ALLOWED_DRIFT_STEPS = 1;

  private Totp() {}

  public static long stepAt(Instant time) {
    return Math.floorDiv(time.getEpochSecond(), STEP_SECONDS);
  }

  static String code(byte[] secret, long step, String algorithm, int digits) {
    try {
      Mac mac = Mac.getInstance(algorithm);
      mac.init(new SecretKeySpec(secret, algorithm));
      byte[] hash = mac.doFinal(java.nio.ByteBuffer.allocate(8).putLong(step).array());
      int offset = hash[hash.length - 1] & 0x0F;
      int binary =
          ((hash[offset] & 0x7F) << 24)
              | ((hash[offset + 1] & 0xFF) << 16)
              | ((hash[offset + 2] & 0xFF) << 8)
              | (hash[offset + 3] & 0xFF);
      int otp = binary % (int) Math.pow(10, digits);
      return String.format("%0" + digits + "d", otp);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HMAC is part of every JVM", e);
    }
  }

  public static String code(byte[] secret, long step) {
    return code(secret, step, "HmacSHA1", DIGITS);
  }

  /**
   * The time step the code belongs to, if it is right for now ± one step and newer than {@code
   * lastUsedStep}: a code is accepted once only (P-17).
   */
  public static OptionalLong verify(byte[] secret, String code, Instant now, Long lastUsedStep) {
    if (code == null || !code.matches("\\d{" + DIGITS + "}")) {
      return OptionalLong.empty();
    }
    long current = stepAt(now);
    long matched = -1;
    for (long step = current - ALLOWED_DRIFT_STEPS; step <= current + ALLOWED_DRIFT_STEPS; step++) {
      boolean same =
          MessageDigest.isEqual(
              code(secret, step).getBytes(java.nio.charset.StandardCharsets.US_ASCII),
              code.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
      if (same) {
        matched = step;
      }
    }
    if (matched < 0 || (lastUsedStep != null && matched <= lastUsedStep)) {
      return OptionalLong.empty();
    }
    return OptionalLong.of(matched);
  }
}
