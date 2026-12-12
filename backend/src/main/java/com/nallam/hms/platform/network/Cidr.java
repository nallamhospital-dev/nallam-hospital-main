package com.nallam.hms.platform.network;

import java.net.InetAddress;
import java.util.Arrays;

/** An address range such as 192.168.1.0/24 or 2001:db8::/32; a bare address is a range of one. */
public record Cidr(byte[] network, int prefixLength) {

  public Cidr {
    network = network.clone();
  }

  public static Cidr parse(String text) {
    String value = text.trim();
    int slash = value.indexOf('/');
    String address = slash < 0 ? value : value.substring(0, slash);
    InetAddress parsed =
        IpAddresses.parse(address)
            .orElseThrow(() -> new IllegalArgumentException("Not an IP address range: " + text));
    byte[] bytes = parsed.getAddress();
    int max = bytes.length * 8;
    int prefix;
    try {
      prefix = slash < 0 ? max : Integer.parseInt(value.substring(slash + 1));
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("Not an IP address range: " + text, e);
    }
    if (prefix < 0 || prefix > max) {
      throw new IllegalArgumentException("Not an IP address range: " + text);
    }
    return new Cidr(mask(bytes, prefix), prefix);
  }

  /** The range written back in its plain form, e.g. "49.204.118.0/24". */
  public String canonical() {
    try {
      return InetAddress.getByAddress(network).getHostAddress() + "/" + prefixLength;
    } catch (java.net.UnknownHostException e) {
      throw new IllegalStateException(e);
    }
  }

  public boolean isIpv4() {
    return network.length == 4;
  }

  public boolean contains(InetAddress address) {
    byte[] bytes = address.getAddress();
    return bytes.length == network.length && Arrays.equals(mask(bytes, prefixLength), network);
  }

  static byte[] mask(byte[] bytes, int prefix) {
    byte[] out = bytes.clone();
    for (int i = 0; i < out.length; i++) {
      int keep = Math.max(0, Math.min(8, prefix - i * 8));
      out[i] = (byte) (out[i] & (0xFF << (8 - keep)));
    }
    return out;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Cidr c
        && prefixLength == c.prefixLength
        && Arrays.equals(network, c.network);
  }

  @Override
  public int hashCode() {
    return 31 * Arrays.hashCode(network) + prefixLength;
  }

  @Override
  public String toString() {
    try {
      return InetAddress.getByAddress(network).getHostAddress() + "/" + prefixLength;
    } catch (java.net.UnknownHostException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The /24 (IPv4) or /64 (IPv6) network an address belongs to, e.g. "192.168.1.0/24". */
  public static String networkOf(InetAddress address) {
    int prefix = address.getAddress().length == 4 ? 24 : 64;
    return new Cidr(mask(address.getAddress(), prefix), prefix).toString();
  }
}
