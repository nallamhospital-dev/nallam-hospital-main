package com.nallam.hms.platform.settings;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.audit.AuditAction;
import com.nallam.hms.platform.audit.AuditService;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.network.PlaceChecks;
import java.net.InetAddress;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Settings → Workstations (01-platform §4.5, P-9): the counter computers a role may sign in at. The
 * computer is recognised by a random secret in an HttpOnly cookie; only its SHA-256 is kept.
 */
@Service
public class WorkstationAdminService {

  public record Workstation(
      long id,
      String code,
      String name,
      String location,
      boolean active,
      List<Long> roleIds,
      List<String> roleNames,
      LocalDateTime addedAt,
      boolean thisComputer) {}

  public record RoleChoice(long id, String name) {}

  /** Includes the active roles, so the screen needs no access to role management. */
  public record Overview(
      boolean enforce,
      int enforceVersion,
      boolean thisComputerRegistered,
      List<Workstation> list,
      List<RoleChoice> roles) {}

  /** The new workstation and the secret for this browser's cookie; the secret is never stored. */
  public record Registered(Workstation workstation, String deviceSecret) {}

  private static final Logger log = LoggerFactory.getLogger(WorkstationAdminService.class);
  private static final SecureRandom RANDOM = new SecureRandom();

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final SettingsService settings;
  private final PlaceChecks places;

  WorkstationAdminService(
      JdbcClient jdbc, AuditService audit, SettingsService settings, PlaceChecks places) {
    this.jdbc = jdbc;
    this.audit = audit;
    this.settings = settings;
    this.places = places;
  }

  @Transactional(readOnly = true)
  public Overview overview(String deviceSecret) {
    Optional<Long> here = places.identifyWorkstation(deviceSecret);
    SettingsService.Value enforce = settings.read(SettingKey.WORKSTATIONS_ENFORCE);
    List<RoleChoice> roles =
        jdbc.sql("SELECT id, name FROM roles WHERE active ORDER BY name")
            .query((rs, n) -> new RoleChoice(rs.getLong(1), rs.getString(2)))
            .list();
    return new Overview(
        Boolean.parseBoolean(enforce.value()),
        enforce.version(),
        here.isPresent(),
        list(here),
        roles);
  }

  @Transactional
  public Registered register(
      AuthenticatedUser me,
      String name,
      String location,
      Set<Long> roleIds,
      String deviceSecret,
      InetAddress client) {
    if (places.identifyWorkstation(deviceSecret).isPresent()) {
      throw new ConflictException(WorkstationError.ALREADY_REGISTERED);
    }
    Set<Long> roles = new TreeSet<>(roleIds);
    long known =
        roles.isEmpty()
            ? 0
            : jdbc.sql("SELECT COUNT(*) FROM roles WHERE active AND id IN (:ids)")
                .param("ids", roles)
                .query(Long.class)
                .single();
    if (roles.isEmpty() || known != roles.size()) {
      throw new BusinessRuleException(WorkstationError.ROLES_REQUIRED);
    }
    String cleanName = name.strip();
    String cleanLocation = location == null || location.isBlank() ? null : location.strip();
    long next =
        jdbc.sql("SELECT COALESCE(MAX(id), 0) + 1 FROM workstations").query(Long.class).single();
    String code = String.format(Locale.ROOT, "WS-%02d", next);
    byte[] raw = new byte[32];
    RANDOM.nextBytes(raw);
    String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);

    jdbc.sql(
            "INSERT INTO workstations (code, name, location, device_key_hash, created_by, updated_by)"
                + " VALUES (:code, :name, :location, :hash, :by, :by)")
        .param("code", code)
        .param("name", cleanName)
        .param("location", cleanLocation)
        .param("hash", PlaceChecks.sha256Hex(secret))
        .param("by", me.userId())
        .update();
    long id =
        jdbc.sql("SELECT id FROM workstations WHERE code = :code")
            .param("code", code)
            .query(Long.class)
            .single();
    for (long role : roles) {
      jdbc.sql(
              "INSERT INTO workstation_roles (workstation_id, role_id, created_by)"
                  + " VALUES (:ws, :role, :by)")
          .param("ws", id)
          .param("role", role)
          .param("by", me.userId())
          .update();
    }
    Map<String, Object> details = new LinkedHashMap<>();
    details.put("code", code);
    details.put("name", cleanName);
    details.put("roleIds", roles);
    record(me, AuditAction.WORKSTATION_REGISTERED, id, details, client);
    log.info("Workstation registered workstationId={} by userId={}", id, me.userId());
    Workstation made =
        list(Optional.of(id)).stream().filter(w -> w.id() == id).findFirst().orElseThrow();
    return new Registered(made, secret);
  }

  /** Revoked for good: the cookie on that computer stops matching anything. */
  @Transactional
  public void revoke(AuthenticatedUser me, long id, InetAddress client) {
    int changed =
        jdbc.sql(
                "UPDATE workstations SET active = FALSE, device_key_hash = NULL,"
                    + " updated_at = CURRENT_TIMESTAMP(3), updated_by = :by, version = version + 1"
                    + " WHERE id = :id AND active")
            .param("by", me.userId())
            .param("id", id)
            .update();
    if (changed == 0) {
      throw new NotFoundException();
    }
    record(me, AuditAction.WORKSTATION_REVOKED, id, Map.of(), client);
    log.info("Workstation revoked workstationId={} by userId={}", id, me.userId());
  }

  @Transactional
  public Overview setEnforce(
      AuthenticatedUser me, boolean enforce, int version, String deviceSecret, InetAddress client) {
    settings.change(
        me,
        SettingKey.Section.NETWORK,
        List.of(
            new SettingsService.Change(
                SettingKey.WORKSTATIONS_ENFORCE.key(), Boolean.toString(enforce), version)),
        client);
    return overview(deviceSecret);
  }

  private List<Workstation> list(Optional<Long> here) {
    record Row(
        long id, String code, String name, String location, boolean active, LocalDateTime at) {}
    List<Row> rows =
        jdbc.sql(
                "SELECT id, code, name, location, active, created_at FROM workstations"
                    + " ORDER BY active DESC, code")
            .query(
                (rs, n) ->
                    new Row(
                        rs.getLong("id"),
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getString("location"),
                        rs.getBoolean("active"),
                        rs.getObject("created_at", LocalDateTime.class)))
            .list();
    record RoleLink(long workstationId, long roleId, String roleName) {}
    List<RoleLink> links =
        jdbc.sql(
                "SELECT wr.workstation_id, r.id, r.name FROM workstation_roles wr"
                    + " JOIN roles r ON r.id = wr.role_id ORDER BY r.name")
            .query((rs, n) -> new RoleLink(rs.getLong(1), rs.getLong(2), rs.getString(3)))
            .list();
    return rows.stream()
        .map(
            r -> {
              List<RoleLink> mine =
                  links.stream().filter(l -> l.workstationId() == r.id()).toList();
              return new Workstation(
                  r.id(),
                  r.code(),
                  r.name(),
                  r.location(),
                  r.active(),
                  mine.stream().map(RoleLink::roleId).toList(),
                  mine.stream().map(RoleLink::roleName).toList(),
                  r.at(),
                  here.isPresent() && here.get() == r.id() && r.active());
            })
        .toList();
  }

  private void record(
      AuthenticatedUser me,
      AuditAction action,
      long id,
      Map<String, ?> details,
      InetAddress client) {
    audit.record(
        new AuditService.Entry(
            action,
            "WORKSTATION",
            Long.toString(id),
            me.userId(),
            details,
            client.getHostAddress(),
            me.workstationId()));
  }
}
