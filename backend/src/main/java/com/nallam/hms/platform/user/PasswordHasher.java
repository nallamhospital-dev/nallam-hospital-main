package com.nallam.hms.platform.user;

import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Argon2id (D-022) with OWASP's minimum: 19 MiB memory, 2 passes, 1 lane, 16-byte salt, 32-byte
 * hash. One check costs about 100 ms here, slow for guessing and quick enough for sign-in
 * (01-platform §17).
 */
@Component
public class PasswordHasher {

  private static final int SALT_BYTES = 16;
  private static final int HASH_BYTES = 32;
  private static final int LANES = 1;
  private static final int MEMORY_KIB = 19 * 1024;
  private static final int PASSES = 2;

  private final Argon2PasswordEncoder encoder =
      new Argon2PasswordEncoder(SALT_BYTES, HASH_BYTES, LANES, MEMORY_KIB, PASSES);

  // Compared against for unknown or disabled accounts, so their answer takes as long (P-4).
  private final String dummyHash;

  public PasswordHasher() {
    byte[] random = new byte[24];
    new SecureRandom().nextBytes(random);
    this.dummyHash = encoder.encode(Base64.getEncoder().encodeToString(random));
  }

  public String hash(String password) {
    return encoder.encode(password);
  }

  public boolean matches(String password, String hash) {
    return password != null && encoder.matches(password, hash);
  }

  public void burnEqualTime(String password) {
    encoder.matches(password == null ? "" : password, dummyHash);
  }
}
