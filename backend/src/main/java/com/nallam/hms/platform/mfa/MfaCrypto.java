package com.nallam.hms.platform.mfa;

import com.nallam.hms.platform.config.HmsProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Protects two-step secrets with MFA_ENCRYPTION_KEY (D-022). TOTP secrets are AES-256-GCM encrypted
 * and bound to their user, so a row copied to another account does not decrypt. Recovery codes are
 * stored as HMAC-SHA256: a stolen database alone cannot test guesses against them.
 */
@Component
public class MfaCrypto {

  private static final byte FORMAT_V1 = 1;
  private static final int NONCE_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final SecretKeySpec encryptionKey;
  private final SecretKeySpec recoveryKey;
  private final SecureRandom random = new SecureRandom();

  public MfaCrypto(HmsProperties properties) {
    byte[] master;
    try {
      master = Base64.getDecoder().decode(properties.security().mfaEncryptionKey().trim());
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("MFA_ENCRYPTION_KEY must be base64", e);
    }
    if (master.length != 32) {
      throw new IllegalStateException("MFA_ENCRYPTION_KEY must be 32 random bytes in base64");
    }
    // Separate keys per purpose, derived from the one configured secret.
    this.encryptionKey = new SecretKeySpec(hmac(master, "nallam-hms/mfa-secret/v1"), "AES");
    this.recoveryKey = new SecretKeySpec(hmac(master, "nallam-hms/recovery-code/v1"), "HmacSHA256");
  }

  public byte[] newTotpSecret() {
    byte[] secret = new byte[20];
    random.nextBytes(secret);
    return secret;
  }

  public byte[] encrypt(byte[] secret, long userId) {
    try {
      byte[] nonce = new byte[NONCE_BYTES];
      random.nextBytes(nonce);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, encryptionKey, new GCMParameterSpec(TAG_BITS, nonce));
      cipher.updateAAD(aad(userId));
      byte[] sealed = cipher.doFinal(secret);
      return ByteBuffer.allocate(1 + NONCE_BYTES + sealed.length)
          .put(FORMAT_V1)
          .put(nonce)
          .put(sealed)
          .array();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Could not encrypt the two-step secret", e);
    }
  }

  public byte[] decrypt(byte[] stored, long userId) {
    if (stored.length < 1 + NONCE_BYTES + TAG_BITS / 8 || stored[0] != FORMAT_V1) {
      throw new IllegalStateException("Unknown two-step secret format");
    }
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          Cipher.DECRYPT_MODE,
          encryptionKey,
          new GCMParameterSpec(TAG_BITS, stored, 1, NONCE_BYTES));
      cipher.updateAAD(aad(userId));
      return cipher.doFinal(stored, 1 + NONCE_BYTES, stored.length - 1 - NONCE_BYTES);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Two-step secret does not decrypt for this user", e);
    }
  }

  /** Same code in any spacing or case gives the same hash ("abcd-efgh" = "ABCDEFGH"). */
  public String recoveryCodeHash(String code) {
    String normalized = code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    return HexFormat.of().formatHex(hmac(recoveryKey.getEncoded(), normalized));
  }

  private static byte[] aad(long userId) {
    return ("user:" + userId).getBytes(StandardCharsets.UTF_8);
  }

  private static byte[] hmac(byte[] key, String message) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(key, "HmacSHA256"));
      return mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HMAC-SHA256 is part of every JVM", e);
    }
  }
}
