package com.nallam.hms.platform.network;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Optional;
import java.util.regex.Pattern;

/** Parses IP address text without ever doing a DNS lookup. */
public final class IpAddresses {

  // Only digits/dots or hex/colons reach InetAddress, so it can never treat the text as a host
  // name.
  private static final Pattern IPV4 = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");
  private static final Pattern IPV6 = Pattern.compile("^[0-9A-Fa-f:.]+$");

  private IpAddresses() {}

  public static Optional<InetAddress> parse(String text) {
    if (text == null) {
      return Optional.empty();
    }
    String value = text.trim();
    if (value.startsWith("[") && value.endsWith("]")) {
      value = value.substring(1, value.length() - 1);
    }
    boolean v4 = IPV4.matcher(value).matches();
    boolean v6 = !v4 && value.contains(":") && IPV6.matcher(value).matches();
    if (!v4 && !v6) {
      return Optional.empty();
    }
    if (v4 && !validOctets(value)) {
      return Optional.empty();
    }
    try {
      return Optional.of(InetAddress.getByName(value));
    } catch (UnknownHostException e) {
      return Optional.empty();
    }
  }

  private static boolean validOctets(String value) {
    for (String part : value.split("\\.")) {
      if (Integer.parseInt(part) > 255) {
        return false;
      }
    }
    return true;
  }
}
