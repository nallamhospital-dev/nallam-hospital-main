package com.nallam.hms.platform.api.businessdate;

import com.nallam.hms.platform.settings.SettingsCache;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The open business day (01-platform §4.8, K15 §3). Work done before
 * `pharmacy.businessDayStartHour` (hospital time) belongs to the previous day. A new day is opened
 * by the first action that needs it; closing a day is the counters' closing flow (Phase 4).
 */
@Service
public class BusinessDateService {

  private static final int MAX_START_HOUR = 12;

  private final JdbcClient jdbc;
  private final SettingsCache settings;
  private final Clock clock;
  private final TransactionTemplate ownTransaction;

  /** The last day known to have its row, so a busy counter does not write on every bill. */
  private final AtomicReference<LocalDate> opened = new AtomicReference<>();

  BusinessDateService(
      JdbcClient jdbc,
      SettingsCache settings,
      Clock clock,
      PlatformTransactionManager transactions) {
    this.jdbc = jdbc;
    this.settings = settings;
    this.clock = clock;
    this.ownTransaction = new TransactionTemplate(transactions);
    // Opening the day must not vanish if the bill that triggered it is rolled back.
    this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  public LocalDate today() {
    LocalDate day = dateAt(ZonedDateTime.now(clock), startHour());
    if (!day.equals(opened.get())) {
      ownTransaction.executeWithoutResult(
          s ->
              jdbc.sql("INSERT IGNORE INTO business_days (business_date) VALUES (:d)")
                  .param("d", day)
                  .update());
      opened.set(day);
    }
    return day;
  }

  static LocalDate dateAt(ZonedDateTime now, int startHour) {
    return now.minusHours(startHour).toLocalDate();
  }

  private int startHour() {
    int hour =
        settings
            .get("pharmacy.businessDayStartHour")
            .map(s -> Integer.parseInt(s.value().strip()))
            .orElse(0);
    return Math.clamp(hour, 0, MAX_START_HOUR);
  }
}
