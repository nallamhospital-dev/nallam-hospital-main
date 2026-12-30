package com.nallam.hms.common.lab.domain;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Message texts and the WhatsApp link (source §15.1–§15.2). Pure, so table-tested. */
public final class LabMessageRules {

  private static final Pattern HOLE = Pattern.compile("\\{([a-z]+)}");
  private static final Pattern MOBILE = Pattern.compile("[6-9]\\d{9}");
  private static final String COUNTRY = "91";

  private LabMessageRules() {}

  /**
   * Fills {name}, {sid} and so on. A hole without a value is left out, and what a patient or doctor
   * is called is never read as another hole.
   */
  public static String fill(String template, Map<String, String> values) {
    Matcher m = HOLE.matcher(template);
    StringBuilder out = new StringBuilder();
    while (m.find()) {
      String v = values.get(m.group(1));
      m.appendReplacement(out, Matcher.quoteReplacement(v == null ? "" : v));
    }
    m.appendTail(out);
    return out.toString().strip().replaceAll(" {2,}", " ");
  }

  /** Ten digits, whatever was typed around them: "+91 98765-43210" is 9876543210. */
  public static Optional<String> mobile(String typed) {
    if (typed == null) {
      return Optional.empty();
    }
    String d = typed.replaceAll("[\\s()+-]", "");
    if (d.length() == 12 && d.startsWith(COUNTRY)) {
      d = d.substring(2);
    } else if (d.length() == 11 && d.startsWith("0")) {
      d = d.substring(1);
    }
    return MOBILE.matcher(d).matches() ? Optional.of(d) : Optional.empty();
  }

  public static String link(String mobile, String text) {
    return "https://wa.me/"
        + COUNTRY
        + mobile
        + "?text="
        + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
  }
}
