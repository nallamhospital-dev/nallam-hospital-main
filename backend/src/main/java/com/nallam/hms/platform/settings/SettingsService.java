package com.nallam.hms.platform.settings;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.CommonError;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.audit.AuditAction;
import com.nallam.hms.platform.audit.AuditService;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.auth.OwnerAlert;
import java.net.InetAddress;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads and changes the Owner's settings (01-platform §4.6, K15). */
@Service
public class SettingsService {

  public record Value(String key, String value, int version) {}

  public record Change(String key, String value, int version) {}

  /** A setting changed; listeners refresh what they derived from it. */
  public record SettingChanged(String key) {}

  private static final Logger log = LoggerFactory.getLogger(SettingsService.class);

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final ApplicationEventPublisher events;
  private final SettingsCache cache;

  SettingsService(
      JdbcClient jdbc, AuditService audit, ApplicationEventPublisher events, SettingsCache cache) {
    this.cache = cache;
    this.jdbc = jdbc;
    this.audit = audit;
    this.events = events;
  }

  public boolean flag(SettingKey key) {
    return "true".equals(read(key).value());
  }

  public String text(SettingKey key) {
    return read(key).value();
  }

  public Value read(SettingKey key) {
    return toValue(key, cache.get(key.key()));
  }

  private Value readFresh(SettingKey key) {
    return toValue(key, cache.fresh(key.key()));
  }

  private static Value toValue(SettingKey key, Optional<SettingsCache.Stored> stored) {
    return stored
        .map(s -> new Value(key.key(), s.value(), s.version()))
        .orElseThrow(() -> new IllegalStateException("Setting missing: " + key.key()));
  }

  @Transactional(readOnly = true)
  public Map<SettingKey, Value> section(SettingKey.Section section) {
    Map<SettingKey, Value> values = new EnumMap<>(SettingKey.class);
    for (SettingKey key : SettingKey.values()) {
      if (key.section() == section) {
        values.put(key, read(key));
      }
    }
    return values;
  }

  /** The values shown before sign-in: name, city, tagline and the sign-in banner text. */
  @Transactional(readOnly = true)
  public Map<String, String> branding() {
    Map<String, String> values = new LinkedHashMap<>();
    for (SettingKey key : SettingKey.values()) {
      if (key.isBranding()) {
        values.put(key.key(), read(key).value());
      }
    }
    return values;
  }

  /**
   * Saves several settings of one section in one transaction: all or none. A stale version (someone
   * else saved first) refuses the whole save.
   */
  @Transactional
  public void change(
      AuthenticatedUser me, SettingKey.Section section, List<Change> changes, InetAddress client) {
    for (Change change : changes) {
      SettingKey key =
          SettingKey.of(change.key())
              .filter(k -> k.section() == section)
              .orElseThrow(
                  () -> new BusinessRuleException(SettingsError.UNKNOWN_SETTING, change.key()));
      String value =
          key.clean(change.value())
              .orElseThrow(() -> new BusinessRuleException(SettingsError.INVALID_VALUE, key.key()));
      Value before = readFresh(key);
      if (before.version() != change.version()) {
        throw new ConflictException(CommonError.STALE_VERSION);
      }
      if (before.value().equals(value)) {
        continue;
      }
      String json = key.type() == SettingKey.Type.TEXT ? "JSON_QUOTE(:v)" : "CAST(:v AS JSON)";
      int updated =
          jdbc.sql(
                  "UPDATE settings SET value = "
                      + json
                      + ", version = version + 1, updated_at = CURRENT_TIMESTAMP(3), updated_by = :by"
                      + " WHERE setting_key = :k AND version = :version")
              .param("v", value)
              .param("by", me.userId())
              .param("k", key.key())
              .param("version", before.version())
              .update();
      if (updated != 1) {
        throw new ConflictException(CommonError.STALE_VERSION);
      }
      cache.evictAfterCommit(key.key());
      Map<String, Object> details = new LinkedHashMap<>();
      details.put("key", key.key());
      details.put("before", before.value());
      details.put("after", value);
      audit.record(
          new AuditService.Entry(
              section == SettingKey.Section.NETWORK
                  ? AuditAction.NETWORK_CHANGED
                  : AuditAction.HOSPITAL_SETUP_CHANGED,
              "SETTING",
              key.key(),
              me.userId(),
              details,
              client.getHostAddress(),
              me.workstationId()));
      if (section == SettingKey.Section.NETWORK) {
        events.publishEvent(new OwnerAlert.NetworkSettingChanged(me.userId(), key.key(), value));
      }
      events.publishEvent(new SettingChanged(key.key()));
      log.info("Setting changed key={} by userId={}", key.key(), me.userId());
    }
  }
}
