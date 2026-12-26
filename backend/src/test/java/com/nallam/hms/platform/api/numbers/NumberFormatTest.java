package com.nallam.hms.platform.api.numbers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The K17 examples, character for character. */
class NumberFormatTest {

  private static final LocalDate DAY = LocalDate.of(2026, 12, 11);

  @ParameterizedTest
  @CsvSource({
    "PATIENT, 26101, NH-UH-026101",
    "OPD_BILL, 1, NH-OPD-A000001",
    "OPD_BILL, 431, NH-OPD-A000431",
    "LAB_BILL, 1, NH-LB-A000001",
    "PHARMACY_BILL, 1234, NH-PH-A001234",
    "IP_BILL, 40, NH-IP-A000040",
    "RECEIPT, 512, RCT-2026-000512",
    "IP_ADMISSION, 42, IPA-2026-0042",
    "GRN, 57, GRN-2026-0057",
    "STOCK_TRANSFER, 101, TRF-2026-0101",
    "LAB_SID, 4010063, 04010063",
    "LAB_ORDER, 164, ORD-00164",
    "LAB_REPORT, 91, LR-2026-00091",
    "KIT_MOVEMENT, 120, KMV-00120",
    "MRD_RECORD, 42, MRD/2026/00042",
    "DISCHARGE_SUMMARY, 12, DS-0012",
    "SHIFT, 88, SFT-00088",
  })
  void matchesTheDocumentedFormat(NumberKey key, long value, String expected) {
    assertThat(NumberService.format(key, DAY, "", value)).isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({"OP_TOKEN, GM-012", "LAB_TOKEN, GM-012"})
  void opTokensCarryTheDepartment(NumberKey key, String expected) {
    assertThat(NumberService.format(key, DAY, "GM-", 12)).isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({
    "PATIENT, -",
    "OPD_BILL, -",
    "PHARMACY_BILL, -",
    "GRN, 2026",
    "RECEIPT, 2026",
    "OP_TOKEN, 2026-12-11"
  })
  void periodFollowsTheResetRule(NumberKey key, String period) {
    assertThat(NumberService.periodOf(key, DAY)).isEqualTo(period);
  }

  @ParameterizedTest
  @CsvSource({"PATIENT, 1234567, NH-UH-1234567"})
  void aSeriesThatOutgrowsItsDigitsWidensInsteadOfRepeating(
      NumberKey key, long value, String expected) {
    assertThat(NumberService.format(key, DAY, "", value)).isEqualTo(expected);
  }

  @ParameterizedTest(name = "count {1} → {2}")
  @CsvSource({
    "OPD_BILL, 999998, NH-OPD-A999998",
    "OPD_BILL, 999999, NH-OPD-A999999",
    "OPD_BILL, 1000000, NH-OPD-B000001",
    "OPD_BILL, 1000001, NH-OPD-B000002",
    "OPD_BILL, 1999998, NH-OPD-B999999",
    "OPD_BILL, 1999999, NH-OPD-C000001",
    "IP_BILL, 25999974, NH-IP-Z999999"
  })
  void billSeriesMoveToTheNextLetterAfterNineNines(NumberKey key, long value, String expected) {
    assertThat(NumberService.format(key, DAY, "", value)).isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({"0", "25999975"})
  void billSeriesNeverWrapBackToTheStart(long value) {
    assertThatThrownBy(() -> NumberService.format(NumberKey.OPD_BILL, DAY, "", value))
        .isInstanceOf(IllegalStateException.class);
  }
}
