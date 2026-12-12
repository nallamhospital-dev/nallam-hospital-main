package com.nallam.hms.platform.settings;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Settings in memory (docs/ai/08 rule 6): several are read on every request (sign-in rules, the
 * business day, branding). Every write through the app clears its key once the transaction has
 * committed, so a change shows at once. The short expiry only covers a change made outside the app,
 * for example by hand in the database.
 */
@Component
public class SettingsCache {

  /** A setting as stored: the value without JSON quotes, and its edit version. */
  public record Stored(String value, int version) {}

  private static final Duration SAFETY_EXPIRY = Duration.ofSeconds(60);

  private final JdbcClient jdbc;
  private final Cache<String, Optional<Stored>> values =
      Caffeine.newBuilder().expireAfterWrite(SAFETY_EXPIRY).maximumSize(500).build();

  SettingsCache(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<Stored> get(String key) {
    // A key this transaction has changed is read from the database (its own uncommitted value)
    // and not cached, so a rollback can never leave a value in memory that was never saved.
    if (changedInThisTransaction().contains(key)) {
      return load(key);
    }
    return values.get(key, this::load);
  }

  /** Read past the cache: for a save that checks the version it is about to change. */
  public Optional<Stored> fresh(String key) {
    return load(key);
  }

  /**
   * Clears the key after the current transaction commits (at once when there is none). Clearing
   * earlier would let a request still inside the old snapshot put the old value back.
   */
  public void evictAfterCommit(String key) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      values.invalidate(key);
      return;
    }
    Set<String> changed = changedInThisTransaction();
    if (changed.isEmpty()) {
      Set<String> keys = new HashSet<>();
      TransactionSynchronizationManager.bindResource(this, keys);
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              values.invalidateAll(keys);
            }

            @Override
            public void afterCompletion(int status) {
              TransactionSynchronizationManager.unbindResourceIfPossible(SettingsCache.this);
            }
          });
      changed = keys;
    }
    changed.add(key);
  }

  @SuppressWarnings("unchecked")
  private Set<String> changedInThisTransaction() {
    Object bound = TransactionSynchronizationManager.getResource(this);
    return bound instanceof Set<?> keys ? (Set<String>) keys : Set.of();
  }

  public void clear() {
    values.invalidateAll();
  }

  private Optional<Stored> load(String key) {
    return jdbc.sql("SELECT JSON_UNQUOTE(value), version FROM settings WHERE setting_key = :k")
        .param("k", key)
        .query((rs, row) -> new Stored(rs.getString(1), rs.getInt(2)))
        .optional();
  }
}
