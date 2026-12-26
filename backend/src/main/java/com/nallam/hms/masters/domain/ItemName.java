package com.nallam.hms.masters.domain;

import java.util.Locale;

/** The name a person reads on every screen, label and bill: the brand, then the strength. */
public final class ItemName {

  private ItemName() {}

  /**
   * Many brands already carry the strength ("Dolo 650" with "650 mg"), so it is not said twice:
   * "Dolo 650 mg", not "Dolo 650 650 mg".
   */
  public static String of(String brand, String strength) {
    if (strength == null || strength.isBlank()) {
      return brand;
    }
    String s = strength.strip();
    if (plain(brand).contains(plain(s))) {
      return brand;
    }
    int digits = 0;
    while (digits < s.length()
        && (Character.isDigit(s.charAt(digits)) || s.charAt(digits) == '.')) {
      digits++;
    }
    String number = s.substring(0, digits);
    return !number.isEmpty() && brand.endsWith(" " + number)
        ? brand + s.substring(digits)
        : brand + " " + s;
  }

  private static String plain(String text) {
    return " " + text.toLowerCase(Locale.ROOT).strip() + " ";
  }
}
