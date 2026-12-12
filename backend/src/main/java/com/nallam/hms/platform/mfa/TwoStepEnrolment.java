package com.nallam.hms.platform.mfa;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * What the user needs to add the account to an authenticator app: the QR image and the same key to
 * type by hand. {@code encryptedSecret} stays on the server (session) until a code confirms it.
 */
public record TwoStepEnrolment(String qrImage, String manualKey, byte[] encryptedSecret) {

  public static TwoStepEnrolment of(
      String issuer, String accountName, byte[] secret, byte[] encryptedSecret) {
    String key = Base32.encode(secret);
    String label = encode(issuer) + ":" + encode(accountName);
    String uri =
        "otpauth://totp/"
            + label
            + "?secret="
            + key
            + "&issuer="
            + encode(issuer)
            + "&algorithm=SHA1&digits="
            + Totp.DIGITS
            + "&period="
            + Totp.STEP_SECONDS;
    return new TwoStepEnrolment(QrCodeSvg.dataUrl(uri), groupsOfFour(key), encryptedSecret);
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
  }

  private static String groupsOfFour(String key) {
    return key.replaceAll("(.{4})(?!$)", "$1 ");
  }
}
