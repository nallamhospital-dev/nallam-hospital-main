package com.nallam.hms.platform.audit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * hash = sha256(prev_hash ‖ canonical row) (01-platform §4.11). The canonical form is fixed text
 * with the details' keys sorted, so the hash can be recomputed from what MySQL gives back (its JSON
 * type reorders keys and spacing).
 */
public final class AuditHasher {

  public static final String GENESIS = "0".repeat(64);

  private static final JsonMapper CANONICAL =
      JsonMapper.builder().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();

  private AuditHasher() {}

  /** One audit row as it is hashed. {@code at} is already truncated to milliseconds. */
  public record Row(
      Instant at,
      Long userId,
      String action,
      String entity,
      String entityId,
      Map<String, ?> details,
      String ip,
      Long workstationId,
      String traceId) {}

  public static String canonicalDetails(Map<String, ?> details) {
    return details == null || details.isEmpty() ? "" : CANONICAL.writeValueAsString(details);
  }

  /**
   * A decimal number in details is written one way today and may be read back another way (1.50
   * becomes 1.5), and then the stored row no longer matches its hash. Money goes in as text.
   */
  static void refuseDecimals(Object value) {
    if (value instanceof java.math.BigDecimal
        || value instanceof Double
        || value instanceof Float) {
      throw new IllegalArgumentException("Audit details hold money as text, never as a decimal");
    }
    if (value instanceof Map<?, ?> map) {
      map.values().forEach(AuditHasher::refuseDecimals);
    } else if (value instanceof Iterable<?> list) {
      list.forEach(AuditHasher::refuseDecimals);
    }
  }

  public static String hash(String prevHash, Row row) {
    String canonical =
        String.join(
            "\u001f",
            prevHash,
            row.at().toString(),
            Objects.toString(row.userId(), ""),
            row.action(),
            row.entity(),
            Objects.toString(row.entityId(), ""),
            canonicalDetails(row.details()),
            Objects.toString(row.ip(), ""),
            Objects.toString(row.workstationId(), ""),
            Objects.toString(row.traceId(), ""));
    try {
      MessageDigest sha = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(sha.digest(canonical.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is part of every JVM", e);
    }
  }

  @SuppressWarnings("unchecked")
  static Map<String, Object> parseDetails(String json) {
    return json == null || json.isBlank() ? Map.of() : CANONICAL.readValue(json, Map.class);
  }
}
