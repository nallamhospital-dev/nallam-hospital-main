package com.nallam.hms.platform.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.platform.config.HmsProperties;
import java.net.InetAddress;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

class CidrTest {

  private static InetAddress ip(String text) {
    return IpAddresses.parse(text).orElseThrow();
  }

  @ParameterizedTest(name = "{0} contains {1}: {2}")
  @CsvSource({
    "192.168.1.0/24, 192.168.1.77, true",
    "192.168.1.0/24, 192.168.2.1, false",
    "117.193.52.40, 117.193.52.40, true",
    "117.193.52.40, 117.193.52.41, false",
    "49.204.118.0/24, 49.204.118.255, true",
    "10.0.0.0/8, 10.255.1.1, true",
    "0.0.0.0/0, 8.8.8.8, true",
    "2001:db8::/32, 2001:db8:1::5, true",
    "2001:db8::/32, 2001:db9::5, false",
    "::1/128, ::1, true",
    "192.168.1.0/24, ::1, false"
  })
  void matchesAddresses(String range, String address, boolean inside) {
    assertThat(Cidr.parse(range).contains(ip(address))).isEqualTo(inside);
  }

  @Test
  void normalisesHostBits() {
    assertThat(Cidr.parse("192.168.1.77/24")).isEqualTo(Cidr.parse("192.168.1.0/24"));
    assertThat(Cidr.parse("192.168.1.77/24").toString()).isEqualTo("192.168.1.0/24");
  }

  @Test
  void refusesNonsense() {
    assertThatThrownBy(() -> Cidr.parse("192.168.1.0/33"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Cidr.parse("hospital.local/24"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Cidr.parse("192.168.1.0/x"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void neverLooksUpHostNames() {
    assertThat(IpAddresses.parse("localhost")).isEmpty();
    assertThat(IpAddresses.parse("example.com")).isEmpty();
    assertThat(IpAddresses.parse("999.1.1.1")).isEmpty();
    assertThat(IpAddresses.parse("[::1]")).isPresent();
  }

  @Test
  void networkOfAnAddressIsItsSlash24OrSlash64() {
    assertThat(Cidr.networkOf(ip("117.193.52.40"))).isEqualTo("117.193.52.0/24");
    assertThat(Cidr.networkOf(ip("2001:db8:1:2:3:4:5:6"))).isEqualTo("2001:db8:1:2:0:0:0:0/64");
  }

  private static ClientIpResolver resolver(String... trusted) {
    return new ClientIpResolver(
        new HmsProperties(
            ZoneId.of("Asia/Kolkata"),
            "http://localhost",
            new HmsProperties.Security(false, "k", List.of(trusted), "HMS_DEVICE"),
            new HmsProperties.Files("local", "unused", null, null, "auto", null, null),
            new HmsProperties.Bootstrap("owner", null)));
  }

  @Test
  void clientCannotFakeItsAddressWithoutOurProxy() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setRemoteAddr("203.0.113.9");
    request.addHeader("X-Real-IP", "192.168.1.10");
    assertThat(resolver("172.16.0.0/12").resolve(request)).isEqualTo(ip("203.0.113.9"));
  }

  @Test
  void ourProxySaysWhoTheClientIs() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setRemoteAddr("172.18.0.5");
    request.addHeader("X-Real-IP", "192.168.1.10");
    assertThat(resolver("172.16.0.0/12").resolve(request)).isEqualTo(ip("192.168.1.10"));
  }

  @Test
  void garbageFromTheProxyFallsBackToThePeer() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setRemoteAddr("172.18.0.5");
    request.addHeader("X-Real-IP", "evil.example.com");
    assertThat(resolver("172.16.0.0/12").resolve(request)).isEqualTo(ip("172.18.0.5"));
  }
}
