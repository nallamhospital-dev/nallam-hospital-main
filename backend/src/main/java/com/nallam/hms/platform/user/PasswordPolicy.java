package com.nallam.hms.platform.user;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;

/**
 * P-2 / docs/ai/07 "Password rules", except history (which needs the stored hashes): 12 to 128
 * characters, not a common or breached password, and not containing the user name or name. On
 * staging only the length counts (strict = false, D-026).
 */
public final class PasswordPolicy {

  private static final String COMMON_LIST = "security/common-passwords.txt";
  // Name parts shorter than this ("Raj", "Ali") are too likely to appear by chance.
  private static final int MIN_NAME_PART = 4;

  private final int minLength;
  private final int maxLength;
  private final Set<String> common;
  private final boolean strict;

  PasswordPolicy(int minLength, int maxLength, Set<String> common, boolean strict) {
    this.minLength = minLength;
    this.maxLength = maxLength;
    this.common = Set.copyOf(common);
    this.strict = strict;
  }

  public static PasswordPolicy withBundledList(int minLength, int maxLength) {
    return new PasswordPolicy(minLength, maxLength, loadCommon(), true);
  }

  /** Length only: for staging, where testers use passwords like "demo123". */
  public static PasswordPolicy lengthOnly(int minLength, int maxLength) {
    return new PasswordPolicy(minLength, maxLength, Set.of(), false);
  }

  public int minLength() {
    return minLength;
  }

  public boolean isStrict() {
    return strict;
  }

  /** The rule in plain words, for the error message and the screen hint. */
  public String describe() {
    return strict
        ? "Password must be "
            + minLength
            + " or more characters and not a common or recently used password."
        : "Password must be " + minLength + " or more characters.";
  }

  public boolean accepts(String password, String username, String fullName) {
    if (password == null) {
      return false;
    }
    int length = password.codePointCount(0, password.length());
    if (length < minLength || length > maxLength || password.isBlank()) {
      return false;
    }
    if (!strict) {
      return true;
    }
    String lower = password.toLowerCase(Locale.ROOT);
    if (common.contains(lower)) {
      return false;
    }
    if (username != null
        && username.length() >= 3
        && lower.contains(username.toLowerCase(Locale.ROOT))) {
      return false;
    }
    if (fullName != null) {
      String whole = fullName.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
      if (whole.length() >= MIN_NAME_PART && lower.contains(whole)) {
        return false;
      }
      for (String part : fullName.toLowerCase(Locale.ROOT).split("[^\\p{L}]+")) {
        if (part.length() >= MIN_NAME_PART && lower.contains(part)) {
          return false;
        }
      }
    }
    return true;
  }

  private static Set<String> loadCommon() {
    Set<String> words = new HashSet<>();
    try (InputStream in = new ClassPathResource(COMMON_LIST).getInputStream();
        BufferedReader reader =
            new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        if (!line.isEmpty() && !line.startsWith("#")) {
          words.add(line.toLowerCase(Locale.ROOT));
        }
      }
    } catch (IOException e) {
      throw new IllegalStateException("Cannot read " + COMMON_LIST, e);
    }
    if (words.isEmpty()) {
      throw new IllegalStateException(COMMON_LIST + " is empty");
    }
    return words;
  }
}
