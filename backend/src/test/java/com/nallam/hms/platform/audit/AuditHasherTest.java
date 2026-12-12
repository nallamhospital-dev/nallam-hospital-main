package com.nallam.hms.platform.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditHasherTest {

  private static AuditHasher.Row row(Map<String, ?> details, String action) {
    return new AuditHasher.Row(
        Instant.parse("2026-12-06T04:45:00.123Z"),
        3L,
        action,
        "USER",
        "3",
        details,
        "192.168.1.20",
        null,
        "8f2c1a9e7b3d4c10");
  }

  @Test
  void sameRowSameHash() {
    assertThat(AuditHasher.hash(AuditHasher.GENESIS, row(Map.of("a", 1), "LOGIN_FAILED")))
        .isEqualTo(AuditHasher.hash(AuditHasher.GENESIS, row(Map.of("a", 1), "LOGIN_FAILED")))
        .hasSize(64);
  }

  @Test
  void detailKeyOrderDoesNotMatter() {
    Map<String, Object> ab = new LinkedHashMap<>();
    ab.put("a", "1");
    ab.put("b", "2");
    Map<String, Object> ba = new LinkedHashMap<>();
    ba.put("b", "2");
    ba.put("a", "1");
    assertThat(AuditHasher.hash(AuditHasher.GENESIS, row(ab, "X")))
        .isEqualTo(AuditHasher.hash(AuditHasher.GENESIS, row(ba, "X")));
  }

  @Test
  void anyChangeChangesTheHash() {
    String base = AuditHasher.hash(AuditHasher.GENESIS, row(Map.of("a", 1), "LOGIN_FAILED"));
    assertThat(AuditHasher.hash(AuditHasher.GENESIS, row(Map.of("a", 2), "LOGIN_FAILED")))
        .isNotEqualTo(base);
    assertThat(AuditHasher.hash(AuditHasher.GENESIS, row(Map.of("a", 1), "USER_SIGNED_IN")))
        .isNotEqualTo(base);
    assertThat(AuditHasher.hash("1".repeat(64), row(Map.of("a", 1), "LOGIN_FAILED")))
        .isNotEqualTo(base);
  }

  @Test
  void detailsSurviveARoundTripThroughJsonText() {
    Map<String, Object> details = Map.of("until", "2026-12-06T05:00:00Z", "lockNumber", 2);
    String stored = "{\"lockNumber\": 2, \"until\": \"2026-12-06T05:00:00Z\"}";
    assertThat(AuditHasher.canonicalDetails(AuditHasher.parseDetails(stored)))
        .isEqualTo(AuditHasher.canonicalDetails(details));
    assertThat(AuditHasher.canonicalDetails(Map.of())).isEmpty();
  }

  @Test
  void moneyGoesIntoDetailsAsTextNeverAsADecimal() {
    AuditHasher.refuseDecimals(Map.of("amount", "100.00", "count", 3, "ok", true));
    assertThatThrownBy(() -> AuditHasher.refuseDecimals(Map.of("amount", new BigDecimal("100.50"))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AuditHasher.refuseDecimals(Map.of("parts", List.of(Map.of("a", 1.5)))))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
