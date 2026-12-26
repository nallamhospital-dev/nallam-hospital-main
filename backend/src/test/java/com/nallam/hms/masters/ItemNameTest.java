package com.nallam.hms.masters;

import static org.assertj.core.api.Assertions.assertThat;

import com.nallam.hms.masters.domain.ItemName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ItemNameTest {

  @ParameterizedTest
  @CsvSource({
    "Dolo 650, 650 mg, Dolo 650 mg",
    "Dolo 650 mg, 650 mg, Dolo 650 mg",
    "Dolo, 650 mg, Dolo 650 mg",
    "Pan 40, 20 mg, Pan 40 20 mg",
    "Dolo 1650, 650 mg, Dolo 1650 650 mg",
    "Cough Syrup, , Cough Syrup"
  })
  void theStrengthIsNotSaidTwice(String brand, String strength, String name) {
    assertThat(ItemName.of(brand, strength)).isEqualTo(name);
  }
}
