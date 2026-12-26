package com.nallam.hms.masters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.masters.domain.LabTestRules;
import com.nallam.hms.masters.domain.LabTestRules.Parameter;
import com.nallam.hms.masters.domain.LabTestRules.Range;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LabTestRulesTest {

  private static BigDecimal n(String v) {
    return v == null || v.isBlank() ? null : new BigDecimal(v);
  }

  private static Parameter num(String low, String high, String cLow, String cHigh, Range... r) {
    return new Parameter(
        "Haemoglobin", "NUM", "g/dL", n(low), n(high), n(cLow), n(cHigh), null, List.of(r));
  }

  private static Range range(String label, String sex, int from, Integer to, boolean pregnant) {
    return new Range(label, sex, from, to, pregnant, n("11"), n("15"), null, null);
  }

  private static LabTestRules.Test test(String code, int tat, Parameter... rows) {
    return new LabTestRules.Test(
        code,
        "Blood count",
        n("350"),
        "Haematology",
        "Blood (EDTA)",
        "EDTA",
        tat,
        null,
        null,
        false,
        false,
        false,
        null,
        List.of(rows));
  }

  private static void refused(LabTestRules.Test t, String words) {
    assertThatThrownBy(() -> LabTestRules.clean(t)).hasMessageContaining(words);
  }

  @Test
  void tidiesTheTestAndDropsWhatTheRowKindDoesNotUse() {
    LabTestRules.Test t =
        LabTestRules.clean(
            test(
                " cbc ",
                4,
                num("12.0", "17", "7", "20"),
                new Parameter("Film", "TEXT", " ", n("1"), n("2"), null, null, "Normal", null)));
    assertThat(t.code()).isEqualTo("CBC");
    assertThat(t.parameters().get(0).low()).isEqualTo(new BigDecimal("12"));
    assertThat(t.parameters().get(1).low()).isNull();
    assertThat(t.parameters().get(1).unit()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"C", "C B", "ABCDEFGHIJKLM", "-AB", "CB#"})
  void refusesABadCode(String code) {
    refused(test(code, 4, num("12", "17", null, null)), "Code");
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 721})
  void refusesAnImpossibleReportTime(int hours) {
    refused(test("CBC", hours, num("12", "17", null, null)), "1 to 720");
  }

  @ParameterizedTest
  @CsvSource({
    "17, 12, , , is more than",
    ", 17, , , enter both",
    "12, 17, 12, , critical low",
    "12, 17, , 17, critical high",
    "12.00001, 17, , , four decimals",
  })
  void refusesLimitsThatContradictEachOther(
      String low, String high, String cLow, String cHigh, String words) {
    refused(test("CBC", 4, num(low, high, cLow, cHigh)), words);
  }

  @Test
  void refusesNoRowsRepeatedNamesAndATextRowWithoutItsNormalResult() {
    refused(test("CBC", 4), "at least one");
    refused(test("CBC", 4, num("1", "2", null, null), num("1", "2", null, null)), "repeated");
    refused(
        test("CBC", 4, new Parameter("Film", "TEXT", null, null, null, null, null, " ", null)),
        "normal result");
  }

  @Test
  void rangesOfTheSamePatientsMayNotOverlapInAge() {
    refused(
        test(
            "CBC",
            4,
            num(
                "12",
                "17",
                null,
                null,
                range("Child", "ANY", 0, 4380, false),
                range("Teen", "ANY", 4380, 6570, false))),
        "overlap");
    refused(
        test("CBC", 4, num("12", "17", null, null, range("Men", "M", 0, null, true))),
        "cannot be for men");
    LabTestRules.clean(
        test(
            "CBC",
            4,
            num(
                "12",
                "17",
                null,
                null,
                range("Child", "ANY", 0, 4379, false),
                range("Women", "F", 4380, null, false),
                range("Pregnant", "F", 4380, null, true))));
  }

  @Test
  void saysWhatChangedInWordsAndNothingWhenOnlyTheWritingDiffers() {
    LabTestRules.Test a = LabTestRules.clean(test("CBC", 4, num("12", "17", "7", "20")));
    LabTestRules.Test same = LabTestRules.clean(test("CBC", 4, num("12.0", "17.00", "7", "20")));
    LabTestRules.Test b = LabTestRules.clean(test("CBC", 6, num("13", "17", "7", "20")));
    assertThat(LabTestRules.changes(a, same)).isEmpty();
    assertThat(LabTestRules.changes(a, b))
        .containsExactly(
            "Report ready in (h): 4 → 6",
            "Haemoglobin: 12–17 (critical 7 / 20) g/dL → 13–17 (critical 7 / 20) g/dL");
  }
}
