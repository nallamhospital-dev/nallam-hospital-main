package com.nallam.hms.platform.api.businessdate;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** K15 §3: bills before the start hour belong to the previous accounting day. */
class BusinessDateTest {

  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  @ParameterizedTest
  @CsvSource({
    "2026-12-12T00:30, 0, 2026-12-12",
    "2026-12-12T05:59, 6, 2026-12-11",
    "2026-12-12T06:00, 6, 2026-12-12",
    "2027-01-01T02:00, 3, 2026-12-31",
  })
  void dayFollowsTheStartHour(String at, int startHour, String day) {
    ZonedDateTime now = java.time.LocalDateTime.parse(at).atZone(IST);
    assertThat(BusinessDateService.dateAt(now, startHour)).isEqualTo(LocalDate.parse(day));
  }
}
