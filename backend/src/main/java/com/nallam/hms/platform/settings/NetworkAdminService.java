package com.nallam.hms.platform.settings;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.audit.AuditAction;
import com.nallam.hms.platform.audit.AuditService;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.auth.OwnerAlert;
import com.nallam.hms.platform.network.Cidr;
import com.nallam.hms.platform.network.PlaceChecks;
import java.net.InetAddress;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Settings → Hospital Network Access: where staff may sign in from (P-8, K15 §1). */
@Service
public class NetworkAdminService {

  public record AllowedNetwork(
      long id, String label, String cidr, boolean active, LocalDateTime addedAt) {}

  public record Switches(
      boolean restrictStaff,
      int restrictStaffVersion,
      boolean ownerAnywhere,
      int ownerAnywhereVersion) {}

  /** Wider than this could take in other people's internet connections. */
  private static final int MIN_IPV4_PREFIX = 16;

  private static final int MIN_IPV6_PREFIX = 48;
  private static final Logger log = LoggerFactory.getLogger(NetworkAdminService.class);

  private final JdbcClient jdbc;
  private final SettingsService settings;
  private final PlaceChecks places;
  private final AuditService audit;
  private final ApplicationEventPublisher events;

  NetworkAdminService(
      JdbcClient jdbc,
      SettingsService settings,
      PlaceChecks places,
      AuditService audit,
      ApplicationEventPublisher events) {
    this.jdbc = jdbc;
    this.settings = settings;
    this.places = places;
    this.audit = audit;
    this.events = events;
  }

  @Transactional(readOnly = true)
  public List<AllowedNetwork> list() {
    return jdbc.sql(
            "SELECT id, label, cidr, active, created_at FROM allowed_networks ORDER BY active DESC, label")
        .query(
            (rs, row) ->
                new AllowedNetwork(
                    rs.getLong("id"),
                    rs.getString("label"),
                    rs.getString("cidr"),
                    rs.getBoolean("active"),
                    rs.getObject("created_at", LocalDateTime.class)))
        .list();
  }

  @Transactional(readOnly = true)
  public Switches switches() {
    SettingsService.Value restrict = settings.read(SettingKey.NETWORK_RESTRICT_STAFF);
    SettingsService.Value anywhere = settings.read(SettingKey.NETWORK_OWNER_ANYWHERE);
    return new Switches(
        "true".equals(restrict.value()),
        restrict.version(),
        "true".equals(anywhere.value()),
        anywhere.version());
  }

  @Transactional
  public AllowedNetwork add(
      AuthenticatedUser me, String label, String address, InetAddress client) {
    Cidr range;
    try {
      range = Cidr.parse(address);
    } catch (IllegalArgumentException e) {
      throw new BusinessRuleException(SettingsError.NETWORK_INVALID);
    }
    if (range.prefixLength() < (range.isIpv4() ? MIN_IPV4_PREFIX : MIN_IPV6_PREFIX)) {
      throw new BusinessRuleException(SettingsError.NETWORK_TOO_WIDE);
    }
    String cidr = range.canonical();
    if (jdbc.sql("SELECT COUNT(*) FROM allowed_networks WHERE cidr = :c")
            .param("c", cidr)
            .query(Long.class)
            .single()
        > 0) {
      throw new ConflictException(SettingsError.NETWORK_EXISTS);
    }
    jdbc.sql(
            "INSERT INTO allowed_networks (cidr, label, active, created_by, updated_by)"
                + " VALUES (:c, :l, TRUE, :by, :by)")
        .param("c", cidr)
        .param("l", label.strip())
        .param("by", me.userId())
        .update();
    AllowedNetwork added =
        list().stream().filter(n -> n.cidr().equals(cidr)).findFirst().orElseThrow();
    changed(me, "ADDED", added, client);
    return added;
  }

  @Transactional
  public AllowedNetwork setActive(
      AuthenticatedUser me, long id, boolean active, InetAddress client) {
    AllowedNetwork network = find(id);
    if (network.active() == active) {
      return network;
    }
    if (!active) {
      requireOwnerStillReachable(me, id, client);
    }
    jdbc.sql(
            "UPDATE allowed_networks SET active = :a, updated_by = :by,"
                + " updated_at = CURRENT_TIMESTAMP(3), version = version + 1 WHERE id = :id")
        .param("a", active)
        .param("by", me.userId())
        .param("id", id)
        .update();
    AllowedNetwork after = find(id);
    changed(me, active ? "ALLOWED" : "BLOCKED", after, client);
    return after;
  }

  @Transactional
  public void remove(AuthenticatedUser me, long id, InetAddress client) {
    AllowedNetwork network = find(id);
    requireOwnerStillReachable(me, id, client);
    jdbc.sql("DELETE FROM allowed_networks WHERE id = :id").param("id", id).update();
    changed(me, "REMOVED", network, client);
  }

  @Transactional
  public Switches changeSwitches(
      AuthenticatedUser me, List<SettingsService.Change> changes, InetAddress client) {
    boolean ownerAnywhereOff =
        changes.stream()
            .anyMatch(
                c ->
                    c.key().equals(SettingKey.NETWORK_OWNER_ANYWHERE.key())
                        && "false".equals(c.value()));
    if (ownerAnywhereOff && !places.isAllowedNetwork(client)) {
      throw new BusinessRuleException(SettingsError.WOULD_LOCK_YOU_OUT);
    }
    settings.change(me, SettingKey.Section.NETWORK, changes, client);
    return switches();
  }

  /**
   * When the Owner is held to the list too, they must not cut off the network they are using now:
   * the next sign-in would be refused and nobody could fix it from inside.
   */
  private void requireOwnerStillReachable(
      AuthenticatedUser me, long leavingId, InetAddress client) {
    if (settings.flag(SettingKey.NETWORK_OWNER_ANYWHERE)) {
      return;
    }
    boolean reachable =
        list().stream()
            .filter(n -> n.active() && n.id() != leavingId)
            .anyMatch(n -> Cidr.parse(n.cidr()).contains(client));
    if (!reachable) {
      throw new BusinessRuleException(SettingsError.WOULD_LOCK_YOU_OUT);
    }
  }

  private AllowedNetwork find(long id) {
    return list().stream()
        .filter(n -> n.id() == id)
        .findFirst()
        .orElseThrow(NotFoundException::new);
  }

  private void changed(
      AuthenticatedUser me, String what, AllowedNetwork network, InetAddress client) {
    Map<String, Object> details = new LinkedHashMap<>();
    details.put("change", what);
    details.put("label", network.label());
    details.put("cidr", network.cidr());
    audit.record(
        new AuditService.Entry(
            AuditAction.NETWORK_CHANGED,
            "ALLOWED_NETWORK",
            Long.toString(network.id()),
            me.userId(),
            details,
            client.getHostAddress(),
            me.workstationId()));
    events.publishEvent(
        new OwnerAlert.NetworkSettingChanged(
            me.userId(), "network.allowed", what + " " + network.cidr()));
    log.info(
        "Allowed network {} id={} by userId={}",
        what.toLowerCase(java.util.Locale.ROOT),
        network.id(),
        me.userId());
  }
}
