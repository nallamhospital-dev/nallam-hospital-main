package com.nallam.hms.platform.mfa;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TotpTest {

  private static final byte[] RFC_SECRET =
      "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

  /** RFC 6238 appendix B, SHA-1 column. */
  @ParameterizedTest
  @CsvSource({
    "59, 94287082",
    "1111111109, 07081804",
    "1111111111, 14050471",
    "1234567890, 89005924",
    "2000000000, 69279037",
    "20000000000, 65353130"
  })
  void matchesRfc6238TestVectors(long epochSeconds, String expected) {
    long step = Totp.stepAt(Instant.ofEpochSecond(epochSeconds));
    assertThat(Totp.code(RFC_SECRET, step, "HmacSHA1", 8)).isEqualTo(expected);
  }

  @Test
  void acceptsCurrentAndNeighbouringStepOnly() {
    Instant now = Instant.ofEpochSecond(1_800_000_000L);
    long step = Totp.stepAt(now);
    assertThat(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, step), now, null)).hasValue(step);
    assertThat(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, step - 1), now, null))
        .hasValue(step - 1);
    assertThat(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, step + 1), now, null))
        .hasValue(step + 1);
    assertThat(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, step - 2), now, null)).isEmpty();
    assertThat(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, step + 2), now, null)).isEmpty();
  }

  @Test
  void aCodeIsAcceptedOnceOnly() {
    Instant now = Instant.ofEpochSecond(1_800_000_000L);
    long step = Totp.stepAt(now);
    String code = Totp.code(RFC_SECRET, step);
    assertThat(Totp.verify(RFC_SECRET, code, now, step)).isEmpty();
    assertThat(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, step - 1), now, step)).isEmpty();
  }

  @Test
  void refusesMalformedCodes() {
    Instant now = Instant.ofEpochSecond(1_800_000_000L);
    assertThat(Totp.verify(RFC_SECRET, null, now, null)).isEmpty();
    assertThat(Totp.verify(RFC_SECRET, "12345", now, null)).isEmpty();
    assertThat(Totp.verify(RFC_SECRET, "12a456", now, null)).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "'', ''",
    "f, MY",
    "fo, MZXQ",
    "foo, MZXW6",
    "foob, MZXW6YQ",
    "fooba, MZXW6YTB",
    "foobar, MZXW6YTBOI"
  })
  void base32MatchesRfc4648(String text, String encoded) {
    byte[] bytes = text.getBytes(StandardCharsets.US_ASCII);
    assertThat(Base32.encode(bytes)).isEqualTo(encoded);
    assertThat(Base32.decode(encoded)).isEqualTo(bytes);
  }
}
