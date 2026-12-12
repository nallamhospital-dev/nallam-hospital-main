package com.nallam.hms.platform.user;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** P-2 with the spec's own examples (01-platform §5). */
class PasswordPolicyTest {

  private final PasswordPolicy policy = PasswordPolicy.withBundledList(12, 128);

  @ParameterizedTest(name = "{0} → {1}")
  @CsvSource({
    "nallam123, false",
    "Kaveri-River-Monsoon-26, true",
    "short-1A, false",
    "password1234, false",
    "PASSWORD1234, false",
    "qwertyuiopasdfghjkl, false",
    "'            ', false",
    "Twelve-chars, true"
  })
  void lengthAndCommonPasswords(String password, boolean accepted) {
    assertThat(policy.accepts(password, "reception1", "Priya Raman")).isEqualTo(accepted);
  }

  @Test
  void refusesThePersonsUsernameOrName() {
    assertThat(policy.accepts("my-reception1-pass", "reception1", "Priya Raman")).isFalse();
    assertThat(policy.accepts("Priya-loves-tea-2026", "reception1", "Priya Raman")).isFalse();
    assertThat(policy.accepts("priyaraman-tea-2026", "reception1", "Priya Raman")).isFalse();
    assertThat(policy.accepts("Kaveri-River-Monsoon-26", "reception1", "Priya Raman")).isTrue();
  }

  @Test
  void shortNamePartsDoNotBlockAPassword() {
    assertThat(policy.accepts("Ali-river-monsoon-26", "ward3", "Ali Khan")).isTrue();
  }

  @Test
  void lengthLimitsCountCharactersNotBytes() {
    assertThat(policy.accepts("a".repeat(129), null, null)).isFalse();
    assertThat(policy.accepts("Kaveri-".repeat(19).substring(0, 128), null, null)).isTrue();
    assertThat(policy.accepts("நல்லம்-மருத்துவமனை", null, null)).isTrue();
    assertThat(policy.accepts(null, null, null)).isFalse();
  }

  @Nested
  class Staging {

    private final PasswordPolicy loose = PasswordPolicy.lengthOnly(6, 128);

    @Test
    void acceptsSimpleTestPasswords() {
      assertThat(loose.accepts("demo123", "reception1", "Priya Raman")).isTrue();
      assertThat(loose.accepts("password", "reception1", "Priya Raman")).isTrue();
    }

    @Test
    void stillNeedsTheMinimumLength() {
      assertThat(loose.accepts("demo1", "reception1", "Priya Raman")).isFalse();
      assertThat(loose.accepts("      ", "reception1", "Priya Raman")).isFalse();
    }

    @Test
    void describesItsRuleInPlainWords() {
      assertThat(loose.describe()).isEqualTo("Password must be 6 or more characters.");
      assertThat(PasswordPolicy.withBundledList(12, 128).describe())
          .isEqualTo(
              "Password must be 12 or more characters and not a common or recently used"
                  + " password.");
    }
  }
}
