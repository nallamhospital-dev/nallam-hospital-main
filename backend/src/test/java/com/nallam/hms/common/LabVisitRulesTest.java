package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.common.lab.api.LabVisits.CameBy;
import com.nallam.hms.common.lab.api.LabVisits.Consent;
import com.nallam.hms.common.lab.api.LabVisits.Request;
import com.nallam.hms.common.lab.domain.LabVisitRules;
import com.nallam.hms.masters.api.LabTestCatalog.LabTestRef;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LabVisitRulesTest {

  private static final LabTestRef CBC = test("CBC", "Blood (EDTA)", "EDTA", false, true);
  private static final LabTestRef HIV = test("HIV", "Blood (Plain)", "PLAIN", true, false);

  private static LabTestRef test(
      String name, String sample, String tube, boolean guarded, boolean pregnancy) {
    return new LabTestRef(1, name, sample, tube, 4, guarded, guarded, guarded, pregnancy);
  }

  private static Request request(Long file, Consent consent) {
    return new Request(null, null, file, consent, null);
  }

  @Test
  void onlyTestsWithTheSameContainerAndSampleShareATube() {
    LabTestRef fasting = test("FBS", "Fluoride", "FLUORIDE", false, false);
    LabTestRef afterFood = test("PPBS", "Fluoride, after food", "FLUORIDE", false, false);
    LabTestRef urine = test("Urine", "Urine", "URINE", false, false);
    LabTestRef stool = test("Stool", "Stool", "URINE", false, false);
    LabTestRef hba1c = test("HbA1c", "Blood (EDTA)", "EDTA", false, false);
    assertThat(
            LabVisitRules.tubes(
                    List.of(CBC, fasting, afterFood, hba1c, urine, stool), Function.identity())
                .values())
        .containsExactly(
            List.of(CBC, hba1c),
            List.of(fasting),
            List.of(afterFood),
            List.of(urine),
            List.of(stool));
  }

  @Test
  void guardedTestsNeedADoctorAndAFullConsent() {
    Consent full = new Consent("Sister Mary", true, true);
    assertThatThrownBy(
            () -> LabVisitRules.check(CameBy.SELF, request(null, full), List.of(CBC, HIV)))
        .hasMessageContaining("HIV cannot be done on a self request");
    assertThatThrownBy(() -> LabVisitRules.check(CameBy.DOCTOR, null, List.of(HIV)))
        .hasMessageContaining("consent for HIV");
    assertThatThrownBy(
            () ->
                LabVisitRules.check(
                    CameBy.DOCTOR, request(null, new Consent("Mary", true, false)), List.of(HIV)))
        .hasMessageContaining("consent");
    assertThatCode(() -> LabVisitRules.check(CameBy.DOCTOR, request(null, full), List.of(HIV)))
        .doesNotThrowAnyException();
    assertThatCode(() -> LabVisitRules.check(CameBy.SELF, null, List.of(CBC)))
        .doesNotThrowAnyException();
  }

  @Test
  void anOutsideDoctorsPrescriptionIsAttached() {
    assertThatThrownBy(() -> LabVisitRules.check(CameBy.OUTSIDE, null, List.of(CBC)))
        .hasMessageContaining("Attach the outside prescription");
    assertThatCode(() -> LabVisitRules.check(CameBy.OUTSIDE, request(9L, null), List.of(CBC)))
        .doesNotThrowAnyException();
  }

  @ParameterizedTest
  @CsvSource({"F, 12, true", "F, 55, true", "F, 11, ", "F, 56, ", "M, 30, "})
  void pregnancyIsKeptOnlyForWomenOfThatAge(String gender, int age, Boolean kept) {
    assertThat(LabVisitRules.pregnancy(gender, age, List.of(CBC), true)).isEqualTo(kept);
    assertThat(LabVisitRules.pregnancy(gender, age, List.of(HIV), true)).isNull();
  }
}
