package com.nallam.hms.platform.mfa;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/** Ten one-time recovery codes like "K7QM4-X9TPA" (01-platform §3), shown to the user once. */
public final class RecoveryCodes {

  public static final int COUNT = 10;
  // No 0/O, 1/I/L, so a code read off paper is typed right.
  private static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
  private static final SecureRandom RANDOM = new SecureRandom();

  private RecoveryCodes() {}

  public static List<String> generate() {
    List<String> codes = new ArrayList<>(COUNT);
    for (int i = 0; i < COUNT; i++) {
      StringBuilder code = new StringBuilder(11);
      for (int c = 0; c < 10; c++) {
        if (c == 5) {
          code.append('-');
        }
        code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
      }
      codes.add(code.toString());
    }
    return List.copyOf(codes);
  }
}
