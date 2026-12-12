package com.nallam.hms.platform.api.settings;

import com.nallam.hms.platform.settings.SettingsCache;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Reads a setting for module code. Only platform screens write settings; a module never does, so a
 * module cannot change a rule it is checked against.
 */
@Service
public class SettingsReader {

  private final SettingsCache cache;

  SettingsReader(SettingsCache cache) {
    this.cache = cache;
  }

  /** The value as text, or empty when the setting is missing or blank. */
  public Optional<String> text(String key) {
    return cache
        .get(key)
        .map(SettingsCache.Stored::value)
        .map(String::strip)
        .filter(s -> !s.isEmpty());
  }

  /**
   * A rupee amount, or empty when missing, blank or not a number: a broken value must switch the
   * rule off rather than charge a wrong amount.
   */
  public Optional<BigDecimal> amount(String key) {
    return text(key)
        .flatMap(
            v -> {
              try {
                BigDecimal value = new BigDecimal(v);
                return value.signum() < 0 ? Optional.empty() : Optional.of(value);
              } catch (NumberFormatException e) {
                return Optional.empty();
              }
            });
  }
}
