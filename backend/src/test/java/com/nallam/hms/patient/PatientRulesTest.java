package com.nallam.hms.patient;

import static org.assertj.core.api.Assertions.assertThat;

import com.nallam.hms.patient.domain.PatientRules;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** K04 §1–2 and §10 checks, without a database. */
class PatientRulesTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

  @ParameterizedTest
  @CsvSource({"9123456789, true", "6000000000, true", "5123456789, false", "912345678, false"})
  void mobileMustBeTenDigitsStartingSixToNine(String mobile, boolean ok) {
    assertThat(PatientRules.MOBILE.matcher(mobile).matches()).isEqualTo(ok);
  }

  @ParameterizedTest
  @CsvSource({
    "1992-01-01, false, 34y",
    "2026-04-10, false, 8 months",
    "2026-11-10, false, 1 month",
    "2026-11-30, false, 12 days",
    "2026-12-12, false, 0 days",
    "2026-01-01, true, under 1 year"
  })
  void aBabysAgeIsSaidInMonthsOrDays(LocalDate dob, boolean estimated, String said) {
    assertThat(PatientRules.ageText(dob, estimated, TODAY)).isEqualTo(said);
  }

  @Test
  void ageOnlyGivesFirstJanuaryMarkedEstimated() {
    PatientRules.BirthDate b = PatientRules.birthDate(null, 34, TODAY);
    assertThat(b.dob()).isEqualTo(LocalDate.of(1992, 1, 1));
    assertThat(b.estimated()).isTrue();
  }

  @Test
  void dateOfBirthWinsAndMayNotBeInTheFuture() {
    assertThat(PatientRules.birthDate(LocalDate.of(1990, 5, 2), 10, TODAY).dob())
        .isEqualTo(LocalDate.of(1990, 5, 2));
    assertThat(PatientRules.birthDate(TODAY.plusDays(1), null, TODAY)).isNull();
    assertThat(PatientRules.birthDate(null, null, TODAY)).isNull();
    assertThat(PatientRules.birthDate(null, 121, TODAY)).isNull();
    assertThat(PatientRules.birthDate(TODAY, null, TODAY).dob()).isEqualTo(TODAY);
  }

  @Test
  void namesCompareTrimmedAndCaseFree() {
    assertThat(PatientRules.cleanName("  ravi   Kumar ")).isEqualTo("ravi Kumar");
    assertThat(PatientRules.nameKey(" Ravi  KUMAR")).isEqualTo("ravi kumar");
  }

  @Test
  void duplicatesNeedAgesWithinOneYear() {
    LocalDate a = LocalDate.of(1990, 6, 1);
    assertThat(PatientRules.sameAgeRoughly(a, LocalDate.of(1991, 6, 1), TODAY)).isTrue();
    assertThat(PatientRules.sameAgeRoughly(a, LocalDate.of(1993, 1, 1), TODAY)).isFalse();
  }

  @ParameterizedTest
  @CsvSource({"+91 98765 43210, 9876543210", "919876543210, 9876543210", "98765-43210, 9876543210"})
  void phoneDigits(String raw, String digits) {
    assertThat(PatientRules.digits(raw)).isEqualTo(digits);
  }
}
