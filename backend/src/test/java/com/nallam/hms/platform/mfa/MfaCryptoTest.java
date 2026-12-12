package com.nallam.hms.platform.mfa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.platform.config.HmsProperties;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class MfaCryptoTest {

  private static final String KEY = "dGVzdC1vbmx5LWtleS1ub3QtYS1zZWNyZXQtMDAwMDA=";

  private static MfaCrypto crypto(String key) {
    return new MfaCrypto(
        new HmsProperties(
            ZoneId.of("Asia/Kolkata"),
            "http://localhost",
            new HmsProperties.Security(false, key, List.of(), "HMS_DEVICE"),
            new HmsProperties.Files("local", "unused", null, null, "auto", null, null),
            new HmsProperties.Bootstrap("owner", null)));
  }

  @Test
  void secretRoundTripsForItsOwnUser() {
    MfaCrypto crypto = crypto(KEY);
    byte[] secret = crypto.newTotpSecret();
    byte[] sealed = crypto.encrypt(secret, 7);
    assertThat(sealed).isNotEqualTo(secret);
    assertThat(crypto.decrypt(sealed, 7)).isEqualTo(secret);
  }

  @Test
  void secretCopiedToAnotherUserDoesNotDecrypt() {
    MfaCrypto crypto = crypto(KEY);
    byte[] sealed = crypto.encrypt(crypto.newTotpSecret(), 7);
    assertThatThrownBy(() -> crypto.decrypt(sealed, 8)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void tamperedSecretDoesNotDecrypt() {
    MfaCrypto crypto = crypto(KEY);
    byte[] sealed = crypto.encrypt(crypto.newTotpSecret(), 7);
    sealed[sealed.length - 1] ^= 1;
    assertThatThrownBy(() -> crypto.decrypt(sealed, 7)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void sameSecretEncryptsDifferentlyEachTime() {
    MfaCrypto crypto = crypto(KEY);
    byte[] secret = crypto.newTotpSecret();
    assertThat(crypto.encrypt(secret, 7)).isNotEqualTo(crypto.encrypt(secret, 7));
  }

  @Test
  void recoveryCodeHashIgnoresCaseSpacesAndDashes() {
    MfaCrypto crypto = crypto(KEY);
    assertThat(crypto.recoveryCodeHash("k7qm4-x9tpa"))
        .isEqualTo(crypto.recoveryCodeHash(" K7QM4 X9TPA "))
        .isNotEqualTo(crypto.recoveryCodeHash("K7QM4-X9TPB"))
        .hasSize(64);
  }

  @Test
  void refusesAKeyThatIsNot32Bytes() {
    assertThatThrownBy(() -> crypto("c2hvcnQ=")).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> crypto("not base64!")).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void recoveryCodesAreTenUniqueReadableCodes() {
    List<String> codes = RecoveryCodes.generate();
    assertThat(codes).hasSize(10).doesNotHaveDuplicates();
    assertThat(codes).allMatch(c -> c.matches("[2-9A-HJKMNP-Z]{5}-[2-9A-HJKMNP-Z]{5}"));
  }

  @Test
  void enrolmentGivesQrImageAndGroupedKey() {
    MfaCrypto crypto = crypto(KEY);
    byte[] secret = crypto.newTotpSecret();
    TwoStepEnrolment enrolment =
        TwoStepEnrolment.of("Nallam HMS", "owner", secret, crypto.encrypt(secret, 1));
    assertThat(enrolment.qrImage()).startsWith("data:image/svg+xml;base64,");
    assertThat(enrolment.manualKey()).matches("([A-Z2-7]{4} )+[A-Z2-7]{1,4}");
    assertThat(Base32.decode(enrolment.manualKey())).isEqualTo(secret);
  }
}
