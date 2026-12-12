package com.nallam.hms.masters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.masters.domain.MasterRules;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MasterRulesTest {

  @ParameterizedTest
  @ValueSource(strings = {"0", "0.5", "350", "350.00", "1200.75", "9999999.99"})
  void acceptsRatesFromZeroToBelowOneCrore(String value) {
    assertThat(MasterRules.rate(new BigDecimal(value)))
        .isEqualByComparingTo(value)
        .extracting(BigDecimal::scale)
        .isEqualTo(2);
  }

  @ParameterizedTest
  @ValueSource(strings = {"-1", "-0.01", "10000000", "12.345", "0.001"})
  void refusesNegativeHugeOrThreeDecimalRates(String value) {
    assertThatThrownBy(() -> MasterRules.rate(new BigDecimal(value)))
        .isInstanceOf(BusinessRuleException.class);
  }

  @Test
  void refusesAMissingRate() {
    assertThatThrownBy(() -> MasterRules.rate(null)).isInstanceOf(BusinessRuleException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "5", "12", "18", "28", "12.00"})
  void knowsTheGstSlabs(String pct) {
    assertThat(MasterRules.gst(new BigDecimal(pct))).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"3", "7.5", "40", "-5"})
  void refusesOtherGstRates(String pct) {
    assertThat(MasterRules.gst(new BigDecimal(pct))).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"33AAKFS4821M1Z2", "29ABCDE1234F1ZW", "07AAACR5055K1Z0"})
  void acceptsWellFormedGstins(String gstin) {
    assertThat(MasterRules.GSTIN.matcher(gstin).matches()).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"33AAKFS4821M1Y2", "3AAKFS4821M1Z2", "33AAKFS4821M0Z2", "33aakfs4821m1z2", ""})
  void refusesMalformedGstins(String gstin) {
    assertThat(MasterRules.GSTIN.matcher(gstin).matches()).isFalse();
  }

  @Test
  void codesAreTrimmedAndUpperCased() {
    assertThat(MasterRules.code("  gm ")).isEqualTo("GM");
    assertThat(MasterRules.code(null)).isEmpty();
  }

  @Test
  void feeAndBedCodesAreReserved() {
    assertThat(MasterRules.reservedCode("CON-D1-NEW")).isTrue();
    assertThat(MasterRules.reservedCode("BED-ICU")).isTrue();
    assertThat(MasterRules.reservedCode("NUR-ICU")).isTrue();
    assertThat(MasterRules.reservedCode("ECG")).isFalse();
  }

  @Test
  void textIsTidiedAndBlankBecomesNull() {
    assertThat(MasterRules.text("  Dolo   650 ")).isEqualTo("Dolo 650");
    assertThat(MasterRules.text("   ")).isNull();
    assertThat(MasterRules.text(null)).isNull();
  }

  @Test
  void theSameBrandAndStrengthMakeTheSameKey() {
    assertThat(MasterRules.itemKey(" Dolo ", "650 mg"))
        .isEqualTo(MasterRules.itemKey("DOLO", "650  MG"))
        .isNotEqualTo(MasterRules.itemKey("Dolo", "500 mg"));
    assertThat(MasterRules.itemKey("Cotton roll", null)).isEqualTo("cotton roll|");
  }
}
