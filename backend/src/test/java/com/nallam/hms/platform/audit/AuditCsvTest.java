package com.nallam.hms.platform.audit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A spreadsheet must never run an exported cell as a formula (CSV injection). */
class AuditCsvTest {

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "USER_SIGNED_IN|\"USER_SIGNED_IN\"",
        "=HYPERLINK(1)|\"'=HYPERLINK(1)\"",
        "+91 98|\"'+91 98\"",
        "-1|\"'-1\"",
        "@SUM(A1)|\"'@SUM(A1)\"",
        "say \"hi\"|\"say \"\"hi\"\"\"",
      })
  void defusesFormulasAndQuotes(String raw, String expected) {
    assertThat(AuditLogService.csv(raw)).isEqualTo(expected);
  }
}
