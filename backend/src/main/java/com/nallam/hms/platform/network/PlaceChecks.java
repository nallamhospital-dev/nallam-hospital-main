package com.nallam.hms.platform.network;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Where a sign-in comes from: allowed networks (P-8) and registered workstations (P-9). */
@Component
public class PlaceChecks {

  /** Result of the workstation check for one role and one computer. */
  public sealed interface WorkstationResult {
    /** The computer is a registered, active workstation ({@code null} id when unknown). */
    record Allowed(Long workstationId) implements WorkstationResult {}

    record Denied() implements WorkstationResult {}
  }

  private final JdbcClient jdbc;

  public PlaceChecks(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public boolean isAllowedNetwork(InetAddress address) {
    List<String> ranges =
        jdbc.sql("SELECT cidr FROM allowed_networks WHERE active").query(String.class).list();
    return ranges.stream().map(Cidr::parse).anyMatch(range -> range.contains(address));
  }

  /** The active workstation this computer's secret belongs to, if any. */
  public Optional<Long> identifyWorkstation(String deviceSecret) {
    if (deviceSecret == null || deviceSecret.isBlank()) {
      return Optional.empty();
    }
    return jdbc.sql("SELECT id FROM workstations WHERE active AND device_key_hash = :hash")
        .param("hash", sha256Hex(deviceSecret))
        .query(Long.class)
        .optional();
  }

  /**
   * With enforcement on, a role that has workstations may sign in only at one of them. A role with
   * none is not restricted (D-024: Billing, Doctor, Nurse and Admin have no workstations yet).
   */
  public WorkstationResult checkWorkstation(long roleId, String deviceSecret, boolean enforce) {
    Optional<Long> workstation = identifyWorkstation(deviceSecret);
    if (!enforce) {
      return new WorkstationResult.Allowed(workstation.orElse(null));
    }
    long assigned =
        jdbc.sql("SELECT COUNT(*) FROM workstation_roles WHERE role_id = :role")
            .param("role", roleId)
            .query(Long.class)
            .single();
    if (assigned == 0) {
      return new WorkstationResult.Allowed(workstation.orElse(null));
    }
    boolean allowed =
        workstation.isPresent()
            && jdbc.sql(
                        "SELECT COUNT(*) FROM workstation_roles WHERE role_id = :role AND workstation_id = :ws")
                    .param("role", roleId)
                    .param("ws", workstation.get())
                    .query(Long.class)
                    .single()
                > 0;
    return allowed
        ? new WorkstationResult.Allowed(workstation.get())
        : new WorkstationResult.Denied();
  }

  public static String sha256Hex(String value) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is part of every JVM", e);
    }
  }
}
