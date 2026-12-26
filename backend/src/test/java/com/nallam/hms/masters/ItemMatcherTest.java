package com.nallam.hms.masters;

import static org.assertj.core.api.Assertions.assertThat;

import com.nallam.hms.masters.domain.ItemMatcher;
import com.nallam.hms.masters.domain.ItemMatcher.How;
import com.nallam.hms.masters.domain.ItemMatcher.Known;
import com.nallam.hms.masters.domain.ItemMatcher.Match;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ItemMatcherTest {

  private static final List<Known> ITEMS =
      List.of(
          new Known(1, "MED-0001", "8901234", "Dolo 650", "650 mg", "Tablet"),
          new Known(2, "MED-0002", null, "Pan 40", "40 mg", "Tablet"),
          new Known(3, "MED-0003", null, "Pan D", "40 mg + 30 mg", "Capsule"),
          new Known(4, "MED-0004", null, "Ascoril LS", null, "Syrup"),
          new Known(5, "MED-0005", null, "Janumet 50/500", "50 mg + 500 mg", "Tablet"),
          new Known(6, "MED-0006", null, "Thyronorm", "50 mcg", "Tablet"),
          new Known(7, "MED-0007", null, "Paracetamol 350", "350 mg", "Tablet"),
          new Known(8, "MED-0008", null, "Zincovit Tablet", "Multivitamin", "Tablet"),
          new Known(9, "MED-0009", null, "Metolar XR 25", "25 mg", "Tablet"),
          new Known(10, "MED-0010", null, "Twin 5", "5 mg", "Tablet"),
          new Known(11, "MED-0011", null, "Twin 5", "5 mg SR", "Tablet"));

  private final ItemMatcher matcher = new ItemMatcher(ITEMS, Map.of("dl650 blister", 1L));

  @ParameterizedTest
  @CsvSource({
    "Dolo 650 Tablet, 1, NAME",
    "DOLO-650 TAB 15S, 1, NAME",
    "dolo 650mg 10x15, 1, NAME",
    "Pan 40 Tablet, 2, NAME",
    "Pan D, 3, NAME",
    "Janumet 50/500 Tablet, 5, NAME",
    "Zincovit Tablet, 8, NAME",
    "MED-0002, 2, CODE",
    "8901234, 1, CODE",
    "DL650  Blister, 1, REMEMBERED",
  })
  void oneCertainItemIsMatched(String name, long id, How how) {
    assertThat(matcher.match(name, null)).isEqualTo(new Match(how, id, List.of()));
  }

  @ParameterizedTest
  @CsvSource({
    "Dolo 500 Tablet",
    "Dolo Tablet",
    "Pan D Tablet",
    "Ascoril LS Tablet",
    "Thyronorm 50 Tablet",
    "Thyronorm 50 mg",
    "Metolar 25 Tablet",
    "Paracip 500 Tablet",
    "Paracetamol 500",
    "Twin 5",
    "Glucobay 50 Tablet",
    "''",
  })
  void anythingLessCertainIsLeftToAPerson(String name) {
    Match m = matcher.match(name, null);
    assertThat(m.itemId()).isNull();
    assertThat(m.how()).isNull();
  }

  @Test
  void suggestionsShareTheBrandAndForgiveOneWrongLetter() {
    assertThat(matcher.match("Pan L Tablet", null).suggestions()).containsExactlyInAnyOrder(2L, 3L);
    assertThat(matcher.match("Metollar XR 25", null).suggestions()).containsExactly(9L);
    assertThat(matcher.match("Paracip 500 Tablet", null).suggestions()).isEmpty();
  }

  @Test
  void aRememberedItemThatIsSwitchedOffIsNotUsed() {
    assertThat(new ItemMatcher(ITEMS, Map.of("old name", 99L)).match("Old name", null).itemId())
        .isNull();
  }

  @Test
  void aCodeCountsOnlyWhenTheNameAgrees() {
    assertThat(matcher.match("Dolo", "MED-0001")).isEqualTo(new Match(How.CODE, 1L, List.of()));
    assertThat(matcher.match("Monocef 1g Injection", "MED-0007"))
        .isEqualTo(new Match(null, null, List.of()));
    assertThat(matcher.match("Pan 40 Tablet", "MED-0007"))
        .isEqualTo(new Match(How.NAME, 2L, List.of()));
    assertThat(matcher.match("Dolo 500 Tablet", "MED-0001").itemId()).isNull();
    assertThat(matcher.match("Pan 40", "MED-0003").suggestions()).startsWith(3L, 2L);
  }
}
