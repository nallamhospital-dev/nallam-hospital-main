package com.nallam.hms.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.nallam.hms.common.lab.domain.LabMessageRules;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Lab Part 3, slice L3b: message texts, mobile numbers and the WhatsApp link (source §15). */
class LabMessageRulesTest {

  @Test
  void aTemplateIsFilledAndANameIsNeverReadAsAnotherHole() {
    assertThat(
            LabMessageRules.fill(
                "Dear {name}, SID {sid} is ready. {phone}",
                Map.of("name", "A {sid} $1", "sid", "00000042")))
        .isEqualTo("Dear A {sid} $1, SID 00000042 is ready.");
  }

  @Test
  void aMobileIsTenDigitsHoweverItWasTyped() {
    assertThat(LabMessageRules.mobile("+91 98765-43210")).contains("9876543210");
    assertThat(LabMessageRules.mobile("09876543210")).contains("9876543210");
    assertThat(LabMessageRules.mobile("9876543210")).contains("9876543210");
    assertThat(LabMessageRules.mobile("12345")).isEmpty();
    assertThat(LabMessageRules.mobile("9876543210 or 9876543211")).isEmpty();
    assertThat(LabMessageRules.mobile(null)).isEmpty();
  }

  @Test
  void theLinkCarriesTheWholeTextSafely() {
    assertThat(LabMessageRules.link("9876543210", "Ready & fine? 1+1 #2"))
        .isEqualTo("https://wa.me/919876543210?text=Ready%20%26%20fine%3F%201%2B1%20%232");
  }
}
